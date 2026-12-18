package pt.studioflow.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import pt.studioflow.model.FaturaStudio;
import pt.studioflow.model.PlanoSubscricao;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.FaturaStudioRepository;
import pt.studioflow.repository.StudioRepository;

class AvisoPagamentoEstudioServiceTest {

    private final StudioRepository studioRepo = mock(StudioRepository.class);
    private final FaturaStudioRepository faturaRepo = mock(FaturaStudioRepository.class);
    private final AlunoRepository alunoRepo = mock(AlunoRepository.class);
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final pt.studioflow.repository.ReciboStudioRepository reciboRepo =
            mock(pt.studioflow.repository.ReciboStudioRepository.class);
    private final pt.studioflow.repository.ComprovativoStudioRepository comprovativoRepo =
            mock(pt.studioflow.repository.ComprovativoStudioRepository.class);
    private final AvisoPagamentoEstudioService service =
            new AvisoPagamentoEstudioService(studioRepo, faturaRepo, alunoRepo, mailSender, reciboRepo, comprovativoRepo);
    private final List<FaturaStudio> faturas = new ArrayList<>();
    private static final YearMonth AGORA = YearMonth.now(ZoneId.of("Europe/Lisbon"));

    AvisoPagamentoEstudioServiceTest() {
        ReflectionTestUtils.setField(service, "mailFrom", "noreply@coreoflow.me");
        ReflectionTestUtils.setField(service, "adminEmail", "admin@exemplo.pt");
        ReflectionTestUtils.setField(service, "bcc", "billing@exemplo.pt");
        when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        when(faturaRepo.findByStudioOrderByAnoDescMesDesc(any())).thenAnswer(i -> faturas);
        when(faturaRepo.findAllByOrderByAnoDescMesDesc()).thenAnswer(i -> faturas);
    }

    /** Texto descodificado de todas as partes da mensagem, mais os nomes dos anexos. */
    private static String texto(jakarta.mail.Part p) throws Exception {
        StringBuilder sb = new StringBuilder();
        if (p.getFileName() != null) sb.append(p.getFileName()).append('\n');
        Object c = p.getContent();
        if (c instanceof String str) sb.append(str);
        else if (c instanceof jakarta.mail.Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) sb.append(texto(mp.getBodyPart(i)));
        }
        return sb.toString();
    }

    private static PlanoSubscricao plano() {
        PlanoSubscricao p = new PlanoSubscricao();
        p.setId(1L);
        p.setNome("Pro");
        p.setPrecoMensal(30);
        return p;
    }

    private static Studio studio(boolean anual, LocalDate inicio) {
        Studio s = new Studio();
        s.setNome("Estúdio");
        s.setEmailContacto("geral@estudio.pt");
        s.setPlano(plano());
        s.setBillingPeriodicidade(anual ? "ANUAL" : "MENSAL");
        s.setBillingInicio(inicio);
        return s;
    }

    private FaturaStudio fatura(Studio s, YearMonth ym, boolean anual) {
        FaturaStudio f = new FaturaStudio();
        f.setStudio(s);
        f.setAno(ym.getYear());
        f.setMes(ym.getMonthValue());
        f.setPeriodicidade(anual ? "ANUAL" : "MENSAL");
        f.setValor(anual ? 300 : 30);
        faturas.add(f);
        return f;
    }

    @Test
    void valorAnualUsaPrecoAnualDoPlanoOu12VezesMensalOuPersonalizado() {
        Studio s = studio(true, LocalDate.of(2027, 3, 1));
        assertThat(AvisoPagamentoEstudioService.valorPeriodo(s)).isEqualTo(360);
        s.getPlano().setPrecoAnual(300.0);
        assertThat(AvisoPagamentoEstudioService.valorPeriodo(s)).isEqualTo(300);
        s.setBillingValor(250.0);
        assertThat(AvisoPagamentoEstudioService.valorPeriodo(s)).isEqualTo(250);
        s.setBillingPeriodicidade("MENSAL");
        s.setBillingValor(null);
        assertThat(AvisoPagamentoEstudioService.valorPeriodo(s)).isEqualTo(30);
    }

    @Test
    void anualSoFaturaNoMesDeRenovacaoEDepoisDoInicio() {
        Studio s = studio(true, LocalDate.of(2027, 3, 15));
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 2))).isFalse();
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 3))).isTrue();
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 4))).isFalse();
        assertThat(service.deveFaturar(s, YearMonth.of(2028, 3))).isTrue();
        assertThat(service.deveFaturar(s, YearMonth.of(2026, 3))).isFalse();
    }

    @Test
    void mensalNaoFaturaAntesDoInicioNemSemPlano() {
        Studio s = studio(false, LocalDate.of(2027, 3, 1));
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 2))).isFalse();
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 5))).isTrue();
        s.setPlano(null);
        assertThat(service.deveFaturar(s, YearMonth.of(2027, 5))).isFalse();
    }

    @Test
    void faturaAnualCobre12Meses() {
        Studio s = studio(true, LocalDate.of(2027, 3, 1));
        FaturaStudio f = fatura(s, YearMonth.of(2027, 3), true);
        assertThat(f.getFim()).isEqualTo(YearMonth.of(2028, 2));
        assertThat(f.cobre(YearMonth.of(2027, 12))).isTrue();
        assertThat(f.cobre(YearMonth.of(2028, 3))).isFalse();
        assertThat(AvisoPagamentoEstudioService.descricaoPeriodo(f)).isEqualTo("março de 2027 a fevereiro de 2028");
    }

    @Test
    void historicoMensalMostraMesesEmFalta() {
        Studio s = studio(false, AGORA.minusMonths(2).atDay(1));
        fatura(s, AGORA.minusMonths(1), false);
        List<AvisoPagamentoEstudioService.LinhaMes> h = service.historico(s);
        assertThat(h).extracting(AvisoPagamentoEstudioService.LinhaMes::mes)
                .containsExactly(AGORA, AGORA.minusMonths(1), AGORA.minusMonths(2));
        assertThat(h.get(0).emFalta()).isTrue();
        assertThat(h.get(1).fatura()).isNotNull();
        assertThat(h.get(2).emFalta()).isTrue();
    }

    @Test
    void historicoAnualMostraMesesCobertosAteAoFimDaAnuidade() {
        Studio s = studio(true, AGORA.minusMonths(1).atDay(1));
        fatura(s, AGORA.minusMonths(1), true);
        List<AvisoPagamentoEstudioService.LinhaMes> h = service.historico(s);
        assertThat(h).hasSize(12);
        assertThat(h.get(0).mes()).isEqualTo(AGORA.plusMonths(10));
        assertThat(h).allMatch(l -> l.fatura() != null && !l.emFalta());
        assertThat(h.get(11).inicioDaFatura()).isTrue();
    }

    @Test
    void lembreteListaSoEstudiosQueNecessitamReciboPorEmitir() throws Exception {
        Studio comRecibo = studio(false, null);
        comRecibo.setNome("Com Recibo");
        comRecibo.setBillingNecessitaRecibo(true);
        comRecibo.setBillingNif("123456789");
        Studio semRecibo = studio(false, null);
        semRecibo.setNome("Sem Recibo");
        fatura(comRecibo, AGORA, false);
        fatura(comRecibo, AGORA.minusMonths(1), false).setReciboEmitidoEm(LocalDate.now());
        fatura(semRecibo, AGORA, false);

        assertThat(service.recibosPorEmitir()).hasSize(1);
        assertThat(service.enviarLembreteRecibos()).isEqualTo(1);
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("admin@exemplo.pt");
        assertThat(m.getSubject()).contains("1 recibo");
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        m.writeTo(out);
        String corpo = out.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(corpo).contains("Com Recibo").contains("123456789").doesNotContain("Sem Recibo");
    }

    @Test
    void lembreteNaoEnviaNadaSemRecibosPorEmitir() throws Exception {
        fatura(studio(false, null), AGORA, false);
        assertThat(service.enviarLembreteRecibos()).isZero();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void gerarEEnviarNaoCriaFaturaAnualForaDoMesDeRenovacao() {
        Studio anual = studio(true, AGORA.plusMonths(1).atDay(1).minusYears(1));
        when(studioRepo.findAll()).thenReturn(List.of(anual));
        when(faturaRepo.findByStudioAndAnoAndMes(any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(java.util.Optional.empty());
        AvisoPagamentoEstudioService.Resultado r = service.gerarEEnviar(AGORA);
        assertThat(r.faturasCriadas()).isZero();
        verify(faturaRepo, times(0)).save(any());
    }

    @Test
    void avisoLevaOReciboCarregadoEmAnexo() throws Exception {
        Studio s = studio(false, null);
        FaturaStudio f = fatura(s, AGORA, false);
        f.setId(7L);
        f.setReciboNome("recibo-dez.pdf");
        pt.studioflow.model.ReciboStudio r = new pt.studioflow.model.ReciboStudio();
        r.setNomeFicheiro("recibo-dez.pdf");
        r.setTipo("application/pdf");
        r.setDados("%PDF-1.4 teste".getBytes());
        when(reciboRepo.findByFatura(f)).thenReturn(java.util.Optional.of(r));
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        service.enviarAviso(f);

        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        m.writeTo(out);
        String raw = out.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(raw).contains("recibo-dez.pdf").contains("application/pdf");
        assertThat(texto(m)).contains("Segue em anexo o recibo")
                .contains("comprovativo de pagamento para billing@exemplo.pt");
        assertThat(f.getAvisoEnviadoEm()).isNotNull();
    }

    @Test
    void avisoSemReciboNaoTemAnexo() throws Exception {
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        service.enviarAviso(f);
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        m.writeTo(out);
        assertThat(out.toString(java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("Segue em anexo");
        verify(reciboRepo, never()).findByFatura(any());
    }

    @Test
    void preparacaoDoDia3CriaFaturasSemEnviarAvisos() {
        Studio s = studio(false, null);
        when(studioRepo.findAll()).thenReturn(List.of(s));
        when(faturaRepo.findByStudioAndAnoAndMes(any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(java.util.Optional.empty());
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        service.tarefaPreparacao();
        verify(faturaRepo, times(1)).save(any());
        verify(mailSender, never()).send(any(MimeMessage.class)); // estúdio não pede recibo: sem lembrete
    }

    @Test
    void exemploComAnexoDeTesteNaoGravaNemUsaBcc() throws Exception {
        ReflectionTestUtils.setField(service, "bcc", "eu@exemplo.pt");
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        service.enviarExemplo(f, "eu@exemplo.pt",
                new AvisoPagamentoEstudioService.Anexo("teste.pdf", "application/pdf", "%PDF".getBytes()));
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        assertThat(m.getSubject()).startsWith("[EXEMPLO]");
        assertThat(m.getRecipients(jakarta.mail.Message.RecipientType.BCC)).isNull();
        assertThat(m.getReplyTo()[0].toString()).isEqualTo("eu@exemplo.pt");
        assertThat(texto(m)).contains("teste.pdf").contains("Segue em anexo o recibo")
                .contains("comprovativo de pagamento para eu@exemplo.pt");
        verify(faturaRepo, never()).save(any());
    }

    @Test
    void situacaoMesMostraEmFaltaAnuidadeEPorPagarPrimeiro() {
        Studio mensal = studio(false, AGORA.minusMonths(3).atDay(1));
        mensal.setId(1L); mensal.setNome("B Mensal sem fatura");
        Studio anual = studio(true, AGORA.minusMonths(2).atDay(1));
        anual.setId(2L); anual.setNome("A Anual");
        Studio pago = studio(false, null);
        pago.setId(3L); pago.setNome("C Pago");
        Studio semPlano = studio(false, null);
        semPlano.setId(4L); semPlano.setPlano(null);
        fatura(anual, AGORA.minusMonths(2), true);
        fatura(pago, AGORA, false).setEstado(FaturaStudio.Estado.PAGA);
        when(studioRepo.findAll()).thenReturn(List.of(mensal, anual, pago, semPlano));

        List<AvisoPagamentoEstudioService.LinhaEstudioMes> l = service.situacaoMes(AGORA);

        assertThat(l).extracting(x -> x.studio().getNome())
                .containsExactly("B Mensal sem fatura", "A Anual", "C Pago");
        assertThat(l.get(0).emFalta()).isTrue();
        assertThat(l.get(1).cobertaPorAnuidade(AGORA)).isTrue();
        assertThat(l.get(2).faturaDoMes(AGORA)).isTrue();
    }

    @Test
    void criarFaturasEmFaltaSoCriaAsQueFaltam() {
        Studio mensal = studio(false, null);
        mensal.setId(1L);
        Studio comFatura = studio(false, null);
        comFatura.setId(2L);
        fatura(comFatura, AGORA, false);
        when(studioRepo.findAll()).thenReturn(List.of(mensal, comFatura));
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        assertThat(service.criarFaturasEmFalta(AGORA)).isEqualTo(1);
        ArgumentCaptor<FaturaStudio> c = ArgumentCaptor.forClass(FaturaStudio.class);
        verify(faturaRepo).save(c.capture());
        assertThat(c.getValue().getStudio()).isSameAs(mensal);
    }

    @Test
    void registarPagamentoComComprovativoGuardaFicheiroEMarcaPaga() {
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(comprovativoRepo.findByFatura(f)).thenReturn(java.util.Optional.empty());
        LocalDate dia = LocalDate.now().minusDays(2);

        service.registarPagamento(f, dia,
                new AvisoPagamentoEstudioService.Anexo("transf.pdf", "application/pdf", "%PDF".getBytes()));

        assertThat(f.getEstado()).isEqualTo(FaturaStudio.Estado.PAGA);
        assertThat(f.getDataPagamento()).isEqualTo(dia);
        assertThat(f.getComprovativoNome()).isEqualTo("transf.pdf");
        ArgumentCaptor<pt.studioflow.model.ComprovativoStudio> c =
                ArgumentCaptor.forClass(pt.studioflow.model.ComprovativoStudio.class);
        verify(comprovativoRepo).save(c.capture());
        assertThat(c.getValue().getDados()).isEqualTo("%PDF".getBytes());
    }

    @Test
    void registarPagamentoSemComprovativoNaoGuardaFicheiro() {
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        service.registarPagamento(f, null, null);
        assertThat(f.getEstado()).isEqualTo(FaturaStudio.Estado.PAGA);
        assertThat(f.getDataPagamento()).isNotNull();
        assertThat(f.temComprovativo()).isFalse();
        verify(comprovativoRepo, never()).save(any());
    }

    @Test
    void comprovativoDoEstudioFicaAAguardarEAvisaOSuperadmin() throws Exception {
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(comprovativoRepo.findByFatura(f)).thenReturn(java.util.Optional.empty());

        service.comprovativoDoEstudio(f,
                new AvisoPagamentoEstudioService.Anexo("transf.pdf", "application/pdf", "%PDF".getBytes()), "estudio:admin");

        assertThat(f.getEstado()).isEqualTo(FaturaStudio.Estado.PENDENTE);
        assertThat(f.aguardaConfirmacao()).isTrue();
        assertThat(f.getComprovativoNome()).isEqualTo("transf.pdf");
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("admin@exemplo.pt");
        assertThat(texto(m)).contains("transf.pdf").contains("estudio:admin");
    }

    @Test
    void comprovativoDoEstudioRecusaFaturaPaga() {
        FaturaStudio f = fatura(studio(false, null), AGORA, false);
        f.setEstado(FaturaStudio.Estado.PAGA);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.comprovativoDoEstudio(f,
                new AvisoPagamentoEstudioService.Anexo("x.pdf", "application/pdf", new byte[1]), null))
                .isInstanceOf(IllegalStateException.class);
        verify(comprovativoRepo, never()).save(any());
    }

    @Test
    void lembreteDia15SoParaAtrasadasComAvisoSemComprovativoNemLembrete() throws Exception {
        LocalDate hoje = LocalDate.of(2027, 1, 15);
        java.time.LocalDateTime avisada = java.time.LocalDateTime.of(2027, 1, 5, 9, 0);
        FaturaStudio atrasada = fatura(studio(false, null), YearMonth.of(2027, 1), false);
        atrasada.setDataVencimento(LocalDate.of(2027, 1, 10));
        atrasada.setAvisoEnviadoEm(avisada);
        FaturaStudio paga = fatura(studio(false, null), YearMonth.of(2027, 1), false);
        paga.setDataVencimento(LocalDate.of(2027, 1, 10));
        paga.setAvisoEnviadoEm(avisada);
        paga.setEstado(FaturaStudio.Estado.PAGA);
        FaturaStudio comComprovativo = fatura(studio(false, null), YearMonth.of(2027, 1), false);
        comComprovativo.setDataVencimento(LocalDate.of(2027, 1, 10));
        comComprovativo.setAvisoEnviadoEm(avisada);
        comComprovativo.setComprovativoEstudioEm(avisada);
        FaturaStudio jaLembrada = fatura(studio(false, null), YearMonth.of(2026, 12), false);
        jaLembrada.setDataVencimento(LocalDate.of(2026, 12, 10));
        jaLembrada.setAvisoEnviadoEm(avisada);
        jaLembrada.setLembreteEnviadoEm(avisada);
        FaturaStudio noPrazo = fatura(studio(false, null), YearMonth.of(2027, 1), false);
        noPrazo.setDataVencimento(LocalDate.of(2027, 1, 20));
        noPrazo.setAvisoEnviadoEm(avisada);

        assertThat(service.faturasParaLembrete(hoje)).containsExactly(atrasada);

        when(faturaRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(reciboRepo.findByFatura(any())).thenReturn(java.util.Optional.empty());
        service.enviarLembrete(atrasada);
        assertThat(atrasada.getLembreteEnviadoEm()).isNotNull();
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(c.capture());
        MimeMessage m = c.getValue();
        m.saveChanges();
        assertThat(m.getSubject()).isEqualTo("CoreoFlow — Lembrete: pagamento de janeiro de 2027 em atraso");
        assertThat(texto(m)).contains("Ainda não recebemos o pagamento da mensalidade").contains("ultrapassado");
    }

    @Test
    void situacaoContaAvisoDepoisDe15DiasESuspensaoSoComBloqueio() {
        Studio st = studio(false, null);
        FaturaStudio f = fatura(st, YearMonth.of(2027, 1), false);
        f.setDataVencimento(LocalDate.of(2027, 1, 10));
        when(faturaRepo.findByStudioOrderByAnoDescMesDesc(st)).thenReturn(faturas);

        assertThat(service.situacaoConta(st, LocalDate.of(2027, 1, 20)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.NORMAL);
        assertThat(service.situacaoConta(st, LocalDate.of(2027, 1, 26)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.AVISO);
        // sem bloqueio automático nunca suspende
        assertThat(service.situacaoConta(st, LocalDate.of(2027, 3, 1)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.AVISO);

        st.setBillingBloqueioAuto(true);
        var sc = service.situacaoConta(st, LocalDate.of(2027, 2, 10));
        assertThat(sc.nivel()).isEqualTo(AvisoPagamentoEstudioService.NivelConta.SUSPENSA);
        assertThat(sc.diasAtraso()).isEqualTo(31);
        assertThat(sc.suspendeEm()).isEqualTo(LocalDate.of(2027, 2, 10));

        // comprovativo enviado pelo estúdio repõe o acesso
        f.setComprovativoEstudioEm(java.time.LocalDateTime.of(2027, 2, 10, 10, 0));
        assertThat(service.situacaoConta(st, LocalDate.of(2027, 2, 10)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.NORMAL);

        // "sem avisos nem suspensão até"
        f.setComprovativoEstudioEm(null);
        st.setBillingDesbloqueadoAte(LocalDate.of(2027, 2, 28));
        assertThat(service.situacaoConta(st, LocalDate.of(2027, 2, 20)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.NORMAL);
        assertThat(service.situacaoConta(st, LocalDate.of(2027, 3, 1)).nivel())
                .isEqualTo(AvisoPagamentoEstudioService.NivelConta.SUSPENSA);
    }
}
