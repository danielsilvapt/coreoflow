package pt.studioflow.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "fatura_studio")
public class FaturaStudio {

    public enum Estado { PENDENTE, PAGA, VENCIDA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "studio_id", nullable = false)
    private Studio studio;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "plano_id")
    private PlanoSubscricao plano;

    @Column(nullable = false)
    private int ano;

    @Column(nullable = false)
    private int mes;

    @Column(nullable = false)
    private double valor;

    @Column(name = "alunos_ativos")
    private int alunosAtivos;

    @Column(name = "data_emissao", nullable = false)
    private LocalDate dataEmissao = LocalDate.now();

    @Column(name = "data_vencimento")
    private LocalDate dataVencimento;

    @Column(name = "data_pagamento")
    private LocalDate dataPagamento;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Estado estado = Estado.PENDENTE;

    /** Quando foi enviado o aviso de pagamento ao estúdio (nulo = ainda não enviado). */
    @Column(name = "aviso_enviado_em")
    private java.time.LocalDateTime avisoEnviadoEm;

    /** Lembrete de pagamento em atraso (dia 15), enviado uma única vez. */
    @Column(name = "lembrete_enviado_em")
    private java.time.LocalDateTime lembreteEnviadoEm;

    /** "MENSAL" (nulo) ou "ANUAL": uma fatura anual cobre 12 meses a partir de ano/mes. */
    @Column(name = "periodicidade")
    private String periodicidade;

    /** Quando o superadmin emitiu o recibo ao estúdio (nulo = por emitir). */
    @Column(name = "recibo_emitido_em")
    private LocalDate reciboEmitidoEm;

    /** Nome do ficheiro do recibo carregado (nulo = sem ficheiro). O conteúdo está em ReciboStudio. */
    @Column(name = "recibo_nome")
    private String reciboNome;

    /** Nome do ficheiro do comprovativo de pagamento (nulo = sem). O conteúdo está em ComprovativoStudio. */
    @Column(name = "comprovativo_nome")
    private String comprovativoNome;

    /** Quando o estúdio enviou o comprovativo pela app (nulo = não enviou). Fica até confirmarmos o pagamento. */
    @Column(name = "comprovativo_estudio_em")
    private LocalDateTime comprovativoEstudioEm;

    public LocalDateTime getComprovativoEstudioEm() { return comprovativoEstudioEm; }
    public void setComprovativoEstudioEm(LocalDateTime v) { this.comprovativoEstudioEm = v; }
    /** Por pagar, mas o estúdio já enviou o comprovativo: falta confirmar. */
    public boolean aguardaConfirmacao() { return estado != Estado.PAGA && comprovativoEstudioEm != null; }

    public String getComprovativoNome() { return comprovativoNome; }
    public void setComprovativoNome(String comprovativoNome) { this.comprovativoNome = comprovativoNome; }
    public boolean temComprovativo() { return comprovativoNome != null; }

    public String getReciboNome() { return reciboNome; }
    public void setReciboNome(String reciboNome) { this.reciboNome = reciboNome; }
    public boolean temReciboFicheiro() { return reciboNome != null; }

    public boolean isAnual() { return "ANUAL".equals(periodicidade); }
    public String getPeriodicidade() { return periodicidade == null ? "MENSAL" : periodicidade; }
    public void setPeriodicidade(String periodicidade) { this.periodicidade = periodicidade; }
    public LocalDate getReciboEmitidoEm() { return reciboEmitidoEm; }
    public void setReciboEmitidoEm(LocalDate reciboEmitidoEm) { this.reciboEmitidoEm = reciboEmitidoEm; }
    public java.time.YearMonth getInicio() { return java.time.YearMonth.of(ano, mes); }
    /** Último mês coberto por esta fatura. */
    public java.time.YearMonth getFim() { return getInicio().plusMonths(isAnual() ? 11 : 0); }
    public boolean cobre(java.time.YearMonth ym) { return !ym.isBefore(getInicio()) && !ym.isAfter(getFim()); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Studio getStudio() { return studio; }
    public void setStudio(Studio studio) { this.studio = studio; }
    public PlanoSubscricao getPlano() { return plano; }
    public void setPlano(PlanoSubscricao plano) { this.plano = plano; }
    public int getAno() { return ano; }
    public void setAno(int ano) { this.ano = ano; }
    public int getMes() { return mes; }
    public void setMes(int mes) { this.mes = mes; }
    public double getValor() { return valor; }
    public void setValor(double valor) { this.valor = valor; }
    public int getAlunosAtivos() { return alunosAtivos; }
    public void setAlunosAtivos(int alunosAtivos) { this.alunosAtivos = alunosAtivos; }
    public LocalDate getDataEmissao() { return dataEmissao; }
    public void setDataEmissao(LocalDate dataEmissao) { this.dataEmissao = dataEmissao; }
    public LocalDate getDataVencimento() { return dataVencimento; }
    public void setDataVencimento(LocalDate dataVencimento) { this.dataVencimento = dataVencimento; }
    public LocalDate getDataPagamento() { return dataPagamento; }
    public void setDataPagamento(LocalDate dataPagamento) { this.dataPagamento = dataPagamento; }
    public Estado getEstado() { return estado; }
    public void setEstado(Estado estado) { this.estado = estado; }
    public java.time.LocalDateTime getAvisoEnviadoEm() { return avisoEnviadoEm; }
    public void setAvisoEnviadoEm(java.time.LocalDateTime avisoEnviadoEm) { this.avisoEnviadoEm = avisoEnviadoEm; }
    public java.time.LocalDateTime getLembreteEnviadoEm() { return lembreteEnviadoEm; }
    public void setLembreteEnviadoEm(java.time.LocalDateTime lembreteEnviadoEm) { this.lembreteEnviadoEm = lembreteEnviadoEm; }
}
