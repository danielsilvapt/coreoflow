package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;

import pt.studioflow.model.Aluno;

/**
 * Ligação Mollie → Vendus: pedidos feitos à API Vendus (cliente procurado/criado antes da
 * Fatura-Recibo) e quem fica como cliente na fatura.
 */
class VendusReciboTest {

    private static final String WS = "https://www.vendus.pt/ws/v1.1/";

    private VendusApiService vendus;
    private MockRestServiceServer server;

    @BeforeEach
    void preparar() {
        vendus = new VendusApiService();
        server = MockRestServiceServer.bindTo(vendus.rest).build();
    }

    /** O MockRestServiceServer substitui a fábrica HTTP, por isso valida-se a real à parte. */
    @Test
    void fabricaHttpSuportaPatch() throws Exception {
        VendusApiService novo = new VendusApiService();
        assertThat(novo.rest.getRequestFactory())
                .isInstanceOf(org.springframework.http.client.JdkClientHttpRequestFactory.class);
        // HttpURLConnection lançava ProtocolException aqui; o HttpClient do JDK aceita PATCH.
        novo.rest.getRequestFactory().createRequest(java.net.URI.create(WS + "clients/1"), HttpMethod.PATCH);
    }

    @Test
    void clienteInexistenteECriadoComEmailEEnvioDeFaturas() {
        server.expect(requestTo(WS + "clients/?fiscal_id=123456789"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Basic a2V5Og==")) // "key:" — chave como utilizador
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("{\"errors\":[{\"message\":\"No data\"}]}")
                        .contentType(MediaType.APPLICATION_JSON));
        server.expect(requestTo(WS + "clients/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.fiscal_id").value("123456789"))
                .andExpect(jsonPath("$.name").value("Maria Mãe"))
                .andExpect(jsonPath("$.email").value("mae@exemplo.pt"))
                .andExpect(jsonPath("$.send_email").value("yes"))
                .andExpect(jsonPath("$.external_reference").value("CF-EE7"))
                .andRespond(withSuccess("{\"id\":\"555\"}", MediaType.APPLICATION_JSON));

        String id = vendus.obterOuCriarCliente("key", new VendusApiService.DadosCliente("123 456 789",
                "Maria Mãe", "mae@exemplo.pt", "Rua A", "2450-000", "Nazaré", "CF-EE7"));

        assertThat(id).isEqualTo("555");
        server.verify();
    }

    @Test
    void testarLigacaoUsaWsEMostraErroDeChaveInvalida() {
        server.expect(requestTo(WS + "registers/?per_page=100"))
                .andExpect(header("Authorization", "Basic a2V5Og=="))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .body("{\"errors\":[{\"code\":\"A001\",\"message\":\"AUTH\"}]}")
                        .contentType(MediaType.APPLICATION_JSON));

        String r = vendus.testarLigacao(" key ");

        assertThat(r).startsWith("Falha na API").contains("AUTH (A001)");
        server.verify();
    }

    @Test
    void clienteExistenteNaoEDuplicadoMasPassaATerEmail() {
        server.expect(requestTo(WS + "clients/?fiscal_id=123456789"))
                .andRespond(withSuccess("[{\"id\":\"77\",\"fiscal_id\":\"123456789\",\"email\":\"\",\"send_email\":\"no\"}]",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(WS + "clients/77"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(jsonPath("$.email").value("a@b.pt"))
                .andExpect(jsonPath("$.send_email").value("yes"))
                .andRespond(withSuccess("{\"id\":\"77\"}", MediaType.APPLICATION_JSON));

        assertThat(vendus.obterOuCriarCliente("key", new VendusApiService.DadosCliente("123456789", "Ana",
                "a@b.pt", null, null, null, "CF-A1"))).isEqualTo("77");
        server.verify();
    }

    @Test
    void semNifProcuraPelaReferenciaDoCoreoflow() {
        server.expect(requestTo(WS + "clients/?external_reference=CF-A9"))
                .andRespond(withSuccess("[{\"id\":\"9\",\"external_reference\":\"CF-A9\",\"email\":\"x@y.pt\",\"send_email\":\"yes\"}]",
                        MediaType.APPLICATION_JSON));

        assertThat(vendus.obterOuCriarCliente("key", new VendusApiService.DadosCliente("999999990", "Rui",
                "x@y.pt", null, null, null, "CF-A9"))).isEqualTo("9");
        server.verify();
    }

    @Test
    void faturaReciboLevaPagamentoTaxaEReferencia() {
        server.expect(requestTo(WS + "documents/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.type").value("FR"))
                .andExpect(jsonPath("$.mode").value("tests"))
                .andExpect(jsonPath("$.register_id").value("12"))
                .andExpect(jsonPath("$.client.id").value("555"))
                .andExpect(jsonPath("$.items[0].gross_price").value("40.00"))
                .andExpect(jsonPath("$.items[0].qty").value(1))
                .andExpect(jsonPath("$.items[0].tax_id").value("ISE"))
                .andExpect(jsonPath("$.items[0].tax_exemption").value("M07"))
                .andExpect(jsonPath("$.payments[0].id").value("31"))
                .andExpect(jsonPath("$.payments[0].amount").value("40.00"))
                .andExpect(jsonPath("$.external_reference").value("CF-PO-3"))
                .andRespond(withSuccess("{\"id\":\"900\",\"number\":\"FR 01T2026/1\"}", MediaType.APPLICATION_JSON));

        VendusApiService.Documento doc = vendus.emitirFaturaRecibo("key", "555", "Mensalidade 11/2026 - Ana",
                new BigDecimal("40"), "31", "12", "ISE", "M07", "CF-PO-3", true);

        assertThat(doc.numero()).isEqualTo("FR 01T2026/1");
        server.verify();
    }

    @Test
    void faturaNaoLevaPagamento() {
        server.expect(requestTo(WS + "documents/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.type").value("FT"))
                .andExpect(jsonPath("$.items[0].gross_price").value("40.00"))
                .andExpect(jsonPath("$.payments").doesNotExist())
                .andExpect(jsonPath("$.external_reference").value("CF-MF-5"))
                .andRespond(withSuccess("{\"id\":\"1\",\"number\":\"FT 01P2026/3\"}", MediaType.APPLICATION_JSON));

        var doc = vendus.emitirFatura("key", "555", "Mensalidade dezembro 2026", new BigDecimal("40"),
                null, "NOR", null, "CF-MF-5", false);

        assertThat(doc.numero()).isEqualTo("FT 01P2026/3");
        server.verify();
    }

    @Test
    void reciboLiquidaAFaturaSemItens() {
        server.expect(requestTo(WS + "documents/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.type").value("RG"))
                .andExpect(jsonPath("$.invoices[0].document_number").value("FT 01P2026/3"))
                .andExpect(jsonPath("$.payments[0].id").value("4"))
                .andExpect(jsonPath("$.payments[0].amount").value("40.00"))
                .andExpect(jsonPath("$.items").doesNotExist())
                .andRespond(withSuccess("{\"id\":\"2\",\"number\":\"RG 01P2026/1\"}", MediaType.APPLICATION_JSON));

        var doc = vendus.emitirRecibo("key", "555", "FT 01P2026/3", new BigDecimal("40"), "4", null,
                "CF-MR-5", false);

        assertThat(doc.numero()).isEqualTo("RG 01P2026/1");
        server.verify();
    }

    @Test
    void pdfEmBinario() {
        byte[] pdf = "%PDF-1.4 teste".getBytes();
        server.expect(requestTo(WS + "documents/123.pdf"))
                .andExpect(header("Authorization", "Basic a2V5Og=="))
                .andRespond(withSuccess(pdf, MediaType.APPLICATION_PDF));

        assertThat(vendus.documentoPdf("key", "123")).isEqualTo(pdf);
    }

    @Test
    void pdfEmBase64NoJson() {
        byte[] pdf = "%PDF-1.4 teste".getBytes();
        String b64 = java.util.Base64.getEncoder().encodeToString(pdf);
        server.expect(requestTo(WS + "documents/123.pdf"))
                .andRespond(withSuccess("{\"output_data\":\"" + b64 + "\"}", MediaType.APPLICATION_JSON));

        assertThat(vendus.documentoPdf("key", "123")).isEqualTo(pdf);
    }

    @Test
    void referenciaDoDocumentoDaMensalidade() {
        pt.studioflow.model.Mensalidade a = new pt.studioflow.model.Mensalidade();
        pt.studioflow.model.Mensalidade b = new pt.studioflow.model.Mensalidade();
        org.springframework.test.util.ReflectionTestUtils.setField(a, "id", 12L);
        org.springframework.test.util.ReflectionTestUtils.setField(b, "id", 9L);
        assertThat(ReciboVendusService.referenciaMensalidade("FR 01P2026/7", java.util.List.of(a, b)))
                .isEqualTo("CF-MR-9");
        assertThat(ReciboVendusService.referenciaMensalidade("FT 01P2026/2", java.util.List.of(a, b)))
                .isEqualTo("CF-MF-9");
        assertThat(ReciboVendusService.tipoDoNumero("RG 01P2026/1")).isEqualTo("RG");
    }

    @Test
    void numerarioEOMetodoDeTipoNU() {
        server.expect(requestTo(WS + "documents/paymentmethods/?per_page=100"))
                .andRespond(withSuccess("[{\"id\":2,\"title\":\"Multibanco\",\"type\":\"CD\",\"status\":\"on\"},"
                        + "{\"id\":3,\"title\":\"Dinheiro antigo\",\"type\":\"NU\",\"status\":\"off\"},"
                        + "{\"id\":4,\"title\":\"Numerário\",\"type\":\"NU\",\"status\":\"on\"}]",
                        MediaType.APPLICATION_JSON));

        var mp = vendus.metodosPagamentoAtivos("key");

        assertThat(mp.numerarioId()).isEqualTo("4");
        assertThat(mp.ativos()).extracting(VendusApiService.Opcao::id).containsExactly("2", "4");
    }

    @Test
    void semTaxaConfiguradaUsaAPredefinidaDaConta() {
        // Métodos como os do Studyo Nazaré: sem "Mollie" → primeiro eletrónico (Multibanco).
        server.expect(requestTo(WS + "documents/paymentmethods/?per_page=100"))
                .andRespond(withSuccess("[{\"id\":1,\"title\":\"Dinheiro\",\"type\":\"NU\",\"status\":\"on\"},"
                        + "{\"id\":2,\"title\":\"Multibanco\",\"type\":\"CD\",\"status\":\"on\"},"
                        + "{\"id\":3,\"title\":\"Conta Corrente\",\"type\":\"DNP\",\"status\":\"on\"}]",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(WS + "documents/"))
                .andExpect(jsonPath("$.items[0].tax_id").doesNotExist())
                .andExpect(jsonPath("$.register_id").doesNotExist())
                .andExpect(jsonPath("$.payments[0].id").value("2"))
                .andExpect(jsonPath("$.mode").value("normal"))
                .andRespond(withSuccess("{\"id\":\"1\",\"number\":\"FR 1\"}", MediaType.APPLICATION_JSON));

        vendus.emitirFaturaRecibo("key", "1", "X", new BigDecimal("10.5"), null, null, null, null, "CF-CC-1", false);
        server.verify();
    }

    @Test
    void metodoPredefinidoPrefereMollieEIgnoraInativos() {
        server.expect(requestTo(WS + "documents/paymentmethods/?per_page=100"))
                .andRespond(withSuccess("[{\"id\":2,\"title\":\"Multibanco\",\"type\":\"CD\",\"status\":\"on\"},"
                        + "{\"id\":8,\"title\":\"Mollie\",\"type\":\"CD\",\"status\":\"off\"},"
                        + "{\"id\":9,\"title\":\"Pagamento Online (Mollie)\",\"type\":\"CD\",\"status\":\"on\"}]",
                        MediaType.APPLICATION_JSON));

        assertThat(vendus.metodoPagamentoPredefinido("key")).isEqualTo("9");
        server.verify();
    }

    @Test
    void erroDoVendusFicaLegivel() {
        server.expect(ExpectedCount.once(), requestTo(WS + "documents/"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .body("{\"errors\":[{\"code\":\"D010\",\"message\":\"Invalid payment method\"}]}")
                        .contentType(MediaType.APPLICATION_JSON));

        try {
            vendus.emitirFaturaRecibo("key", "1", "X", BigDecimal.TEN, "x", null, null, null, "CF-PO-1", false);
            org.junit.jupiter.api.Assertions.fail("devia falhar");
        } catch (VendusApiService.VendusException e) {
            assertThat(e.getMessage()).isEqualTo("Vendus 422: Invalid payment method (D010)");
        }
    }

    @Test
    void documentoJaEmitidoEReaproveitado() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(WS + "documents/?")))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .queryParam("external_reference", "CF-PO-3"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers
                        .queryParam("mode", "normal"))
                .andRespond(withSuccess("[{\"id\":\"900\",\"number\":\"FR 01P2026/5\",\"external_reference\":\"CF-PO-3\",\"status\":\"N\"}]",
                        MediaType.APPLICATION_JSON));

        assertThat(vendus.documentoPorReferencia("key", "CF-PO-3", false))
                .hasValueSatisfying(d -> assertThat(d.numero()).isEqualTo("FR 01P2026/5"));
        server.verify();
    }

    @Test
    void menorComEncarregadoFaturaAoEncarregado() {
        Aluno a = aluno();
        a.setDataNascimento(LocalDate.now().minusYears(10));
        a.setEncarregadoNome("Maria Mãe");
        a.setEncarregadoContribuinte("123456789");
        a.setEncarregadoEmail("mae@exemplo.pt");

        VendusApiService.DadosCliente c = ReciboVendusService.dadosFaturacao(a);

        assertThat(c.nome()).isEqualTo("Maria Mãe");
        assertThat(c.nif()).isEqualTo("123456789");
        assertThat(c.email()).isEqualTo("mae@exemplo.pt");
        assertThat(c.morada()).isEqualTo("Rua A");
        assertThat(c.referenciaExterna()).isEqualTo("CF-EE7");
    }

    @Test
    void adultoFaturaAoProprio() {
        Aluno a = aluno();
        a.setDataNascimento(LocalDate.now().minusYears(30));
        a.setEncarregadoNome("Não usado");

        VendusApiService.DadosCliente c = ReciboVendusService.dadosFaturacao(a);

        assertThat(c.nome()).isEqualTo("Ana Aluna");
        assertThat(c.nif()).isEqualTo("987654321");
        assertThat(c.email()).isEqualTo("ana@exemplo.pt");
        assertThat(c.referenciaExterna()).isEqualTo("CF-A7");
    }

    @Test
    void nifValido() {
        assertThat(VendusApiService.nifValido(" 123 456 789 ")).isEqualTo("123456789");
        assertThat(VendusApiService.nifValido("999999990")).isNull();
        assertThat(VendusApiService.nifValido("1234")).isNull();
        assertThat(VendusApiService.nifValido(null)).isNull();
    }

    private static Aluno aluno() {
        Aluno a = new Aluno();
        a.setId(7L);
        a.setNomeCompleto("Ana Aluna");
        a.setEmail("ana@exemplo.pt");
        a.setNumeroContribuinte("987654321");
        a.setMorada("Rua A");
        return a;
    }
}
