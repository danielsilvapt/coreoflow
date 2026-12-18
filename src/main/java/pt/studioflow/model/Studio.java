package pt.studioflow.model;

import jakarta.persistence.*;

/**
 * Entidade que representa um estúdio (tenant).
 * Cada estúdio tem os seus próprios dados, configurações e utilizadores.
 */
@Entity
@Table(name = "studios")
public class Studio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Nome completo do estúdio (ex: "CoreoFlow") */
    @Column(nullable = false)
    private String nome;

    /**
     * Slug único usado para identificar o estúdio na URL e no login.
     * Ex: "obidosdance", "lisboadance", "portofit"
     */
    @Column(nullable = false, unique = true)
    private String slug;

    /** Email de contacto principal do estúdio */
    @Column
    private String emailContacto;

    /** Cor primária da identidade visual (hex, ex: #FF5D13) */
    @Column(name = "cor_primaria")
    private String corPrimaria = "#4A90E2";

    /** Cor secundária da identidade visual */
    @Column(name = "cor_secundaria")
    private String corSecundaria = "#2D3436";

    /** Logotipo (nome do ficheiro em /images/ ou URL externa) */
    @Column(name = "logo_path")
    private String logoPath;

    /** Se o estúdio está ativo na plataforma */
    @Column(nullable = false)
    private Boolean ativo = true;

    /**
     * Se a plataforma envia emails (de qualquer tipo) para este estúdio.
     * Controlado pelo SUPERADMIN na StudioAdminView. Desligado por defeito —
     * cada estúdio tem de ser explicitamente autorizado (nulo = não envia).
     */
    @Column(name = "enviar_emails")
    private Boolean enviarEmails = false;

    /** Plano de subscrição do estúdio. Nulo = sem plano atribuído. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "plano_id")
    private PlanoSubscricao plano;

    /** Periodicidade da cobrança da subscrição: "MENSAL" (nulo) ou "ANUAL". */
    @Column(name = "billing_periodicidade")
    private String billingPeriodicidade;

    /** Valor personalizado por período (mês ou ano). Nulo = preço do plano. */
    @Column(name = "billing_valor")
    private Double billingValor;

    /**
     * Início da faturação da subscrição. Nos estúdios anuais, o mês desta data é o mês
     * de renovação. Nulo = sem data (mensal: fatura desde sempre).
     */
    @Column(name = "billing_inicio")
    private java.time.LocalDate billingInicio;

    /** O estúdio quer recibo da subscrição: entra no lembrete mensal ao superadmin. */
    @Column(name = "billing_necessita_recibo")
    private Boolean billingNecessitaRecibo = false;

    /** NIF para o recibo da subscrição. */
    @Column(name = "billing_nif")
    private String billingNif;

    /** Notas internas de billing (só superadmin). */
    @Column(name = "billing_notas", columnDefinition = "TEXT")
    private String billingNotas;

    /** Suspende o acesso da equipa quando uma fatura fica muito tempo em atraso (opt-in). */
    @Column(name = "billing_bloqueio_auto")
    private Boolean billingBloqueioAuto;

    /** Ignora avisos e suspensão por atraso até esta data (inclusive). */
    @Column(name = "billing_desbloqueado_ate")
    private java.time.LocalDate billingDesbloqueadoAte;

    /**
     * Módulos ativos — lista separada por vírgulas dos valores de StudioModulo.
     * Nulo ou vazio = todos os módulos ativos (retrocompatibilidade).
     */
    @Column(name = "modulos_ativos", columnDefinition = "TEXT")
    private String modulosAtivos;

    /**
     * Campos do formulário de aluno ativos — lista separada por vírgulas dos valores de CampoAluno.
     * Nulo ou vazio = todos os campos ativos (retrocompatibilidade).
     */
    @Column(name = "campos_aluno", columnDefinition = "TEXT")
    private String camposAluno;

    /**
     * Cards do Dashboard (KPIs do ADMIN) ativos — lista separada por vírgulas dos valores
     * de DashboardCard. Nulo ou vazio = todos os cards ativos (retrocompatibilidade).
     */
    @Column(name = "dashboard_cards_ativos", columnDefinition = "TEXT")
    private String dashboardCardsAtivos;

    /**
     * Faturação automática Vendus ao marcar mensalidade como Faturado.
     * Requer vendusApiKey configurado.
     */
    @Column(name = "faturacao_automatica")
    private Boolean faturacaoAutomatica = false;

    /**
     * Tipo de remuneração dos professores: "HORA" ou "PERCENTAGEM".
     */
    @Column(name = "tipo_remuneracao_prof")
    private String tipoRemuneracaoProf = "HORA";

    /**
     * Valor de referência quando HORA: €/hora de aula regular.
     * Quando PERCENTAGEM, é ignorado (usam-se os campos percProf*).
     */
    @Column(name = "valor_remuneracao_prof")
    private Double valorRemuneracaoProf = 0.0;

    /** €/hora pago em ensaios (fallback: valorRemuneracaoProf). */
    @Column(name = "valor_hora_ensaio_prof")
    private Double valorHoraEnsaioProf;

    /** €/hora pago em aulas privadas/workshops (fallback: valorRemuneracaoProf). */
    @Column(name = "valor_hora_privada_prof")
    private Double valorHoraPrivadaProf;

    /** Percentagem da mensalidade paga ao professor por alunos com 1x/semana. */
    @Column(name = "perc_prof_1x")
    private Double percProf1x;

    /** Percentagem da mensalidade paga ao professor por alunos com 2x/semana. */
    @Column(name = "perc_prof_2x")
    private Double percProf2x;

    /** Percentagem da mensalidade paga ao professor por alunos com 3x/semana. */
    @Column(name = "perc_prof_3x")
    private Double percProf3x;

    /** Percentagem usada para frequências sem valor próprio (fallback). */
    @Column(name = "perc_prof_outras")
    private Double percProfOutras;

    // =====================================================
    // CONFIGURAÇÕES DE MENSALIDADES (por estúdio)
    // =====================================================

    @Column(name = "mensalidade_crianca_1x")
    private Double mensalidadeCrianca1x = 28.0;

    @Column(name = "mensalidade_crianca_2x")
    private Double mensalidadeCrianca2x = 33.0;

    @Column(name = "mensalidade_adulto_1x")
    private Double mensalidadeAdulto1x = 25.0;

    @Column(name = "mensalidade_adulto_2x")
    private Double mensalidadeAdulto2x = 30.0;

    @Column(name = "mensalidade_nao_socio_adicional")
    private Double mensalidadeNaoSocioAdicional = 10.0;

    /**
     * Modelo de preçário usado para calcular as mensalidades: {@code PADRAO}
     * (criança/adulto × 1x/2x, por omissão), {@code HORAS_SEMANA} (tabela única
     * por total de horas de aula por semana do aluno, somadas entre todas as
     * turmas — ver {@link pt.studioflow.config.MensalidadeConfig#valorTabelaHoras})
     * ou {@code MODALIDADES} (aula fixa / 1 modalidade / 2 modalidades / livre
     * trânsito — ver {@link pt.studioflow.config.MensalidadeConfig#valorTabelaModalidades}).
     * Guardado como String (mesmo padrão de {@link #tipoRemuneracaoProf}).
     */
    @Column(name = "modelo_precario")
    private String modeloPrecario = "PADRAO";

    /**
     * Tabela de mensalidades do modelo {@code HORAS_SEMANA}: cada campo é o valor
     * de mensalidade completa para o respetivo total de horas de aula por semana
     * do aluno (somadas entre todas as turmas); {@code tabelaHoras6Mais} cobre 6
     * ou mais horas (ex.: "Passe EDNL"). O valor de meio mês (Setembro, Dezembro,
     * Julho) é sempre metade do valor completo — não tem campo próprio.
     */
    @Column(name = "tabela_horas_1")
    private Double tabelaHoras1 = 35.0;

    @Column(name = "tabela_horas_2")
    private Double tabelaHoras2 = 43.0;

    @Column(name = "tabela_horas_3")
    private Double tabelaHoras3 = 49.0;

    @Column(name = "tabela_horas_4")
    private Double tabelaHoras4 = 56.0;

    @Column(name = "tabela_horas_5")
    private Double tabelaHoras5 = 60.0;

    @Column(name = "tabela_horas_6_mais")
    private Double tabelaHoras6Mais = 65.0;

    /**
     * Tabela do modelo {@code MODALIDADES}: uma só aula por semana numa turma
     * ("aula fixa"), todas as aulas de uma modalidade, de duas modalidades, ou
     * livre trânsito (3 ou mais modalidades). Turmas com mensalidade própria
     * (ex.: pré-ballet, boxe) ficam fora do pacote e são cobradas à parte.
     */
    @Column(name = "tabela_mod_aula_fixa")
    private Double tabelaModAulaFixa = 25.0;

    @Column(name = "tabela_mod_1")
    private Double tabelaMod1 = 40.0;

    @Column(name = "tabela_mod_2")
    private Double tabelaMod2 = 50.0;

    @Column(name = "tabela_mod_livre")
    private Double tabelaModLivre = 65.0;

    /**
     * Modelo {@code HORAS_SEMANA}: cobra meia mensalidade automática em Setembro,
     * Dezembro e Julho. Nulo (estúdios anteriores a esta opção) conta como ligado,
     * para manter o comportamento original.
     */
    @Column(name = "meia_mensalidade_automatica")
    private Boolean meiaMensalidadeAutomatica = true;

    /**
     * Bónus de professores por meta de alunos ativos (cartão "Metas do Professor"
     * no dashboard). Desligado por omissão: nulo conta como desligado.
     */
    @Column(name = "bonus_professores")
    private Boolean bonusProfessores = false;

    /** Nº de alunos ativos que torna o professor elegível para bónus (omissão 20). */
    @Column(name = "meta_bonus_alunos")
    private Integer metaBonusAlunos;

    /**
     * Oferece a primeira mensalidade a alunos novos: ao aceitar a inscrição, as
     * mensalidades do primeiro mês gerado ficam a 0€ e pagas. Não se aplica a
     * renovações. Desligado por omissão.
     */
    @Column(name = "primeira_mensalidade_gratis")
    private Boolean primeiraMensalidadeGratis = false;

    /**
     * Dia do mês em que a mensalidade vence (1–28). Passado esse dia sem pagamento,
     * fica "Em dívida" automaticamente. Nulo = sem vencimento automático — a
     * mensalidade nunca passa a "Em dívida" por si só, fica sempre a critério manual
     * do estúdio (ver {@link pt.studioflow.config.MensalidadeConfig#estadoEfetivo}).
     */
    @Column(name = "dia_limite_pagamento")
    private Integer diaLimitePagamento = 8;

    /**
     * Multa por atraso, em percentagem sobre o valor da mensalidade, aplicada
     * enquanto esta estiver "Em dívida". Por omissão 0% (sem multa) para todos os
     * estúdios - só entra em vigor se o estúdio configurar um valor > 0.
     */
    @Column(name = "multa_atraso_percentagem")
    private Double multaAtrasoPercentagem = 0.0;

    // =====================================================
    // CONFIGURAÇÕES DE DESCONTOS (por estúdio)
    // =====================================================

    @Column(name = "desconto_familiares_euros")
    private Double descontoFamiliaresEuros = 5.0;

    /**
     * Desconto de familiares/irmãos em percentagem sobre a mensalidade. Quando &gt; 0
     * substitui {@link #descontoFamiliaresEuros}. Nulo/0 = usa o valor em euros.
     */
    @Column(name = "desconto_familiares_percentagem")
    private Double descontoFamiliaresPercentagem;

    @Column(name = "desconto_direcao_percentagem")
    private Double descontoDirecaoPercentagem = 50.0;

    @Column(name = "desconto_mais_modalidades_percentagem")
    private Double descontoMaisModalidadesPercentagem = 25.0;

    @Column(name = "desconto_mais65_percentagem")
    private Double descontoMais65Percentagem = 10.0;

    /** Taxa de inscrição cobrada uma vez a novos alunos. */
    @Column(name = "taxa_inscricao")
    private Double taxaInscricao = 0.0;

    /**
     * A ficha de inscrição pergunta "Já é aluno do estúdio?" (obrigatória). Quem responde
     * Sim já frequenta a escola e só se está a registar na app: fica isento da taxa de
     * inscrição. Desligado por omissão.
     */
    @Column(name = "isentar_taxa_alunos_existentes")
    private Boolean isentarTaxaAlunosExistentes = false;

    /**
     * Lembrete automático no dia 30 (último dia em fevereiro) de que a mensalidade do
     * mês seguinte está a pagamento, com link para o portal. Definido pelo SUPERADMIN;
     * desligado por omissão. Com ele ligado, o portal deixa pagar a mensalidade do mês
     * seguinte a partir desse dia.
     */
    @Column(name = "lembrete_mensalidade")
    private Boolean lembreteMensalidade = false;

    /** Último mês (yyyy-MM) cujo lembrete já foi enviado — evita envios repetidos. */
    @Column(name = "lembrete_mensalidade_ultimo_mes", length = 7)
    private String lembreteMensalidadeUltimoMes;

    /** Taxa cobrada ao renovar a matrícula num novo ano letivo. */
    @Column(name = "taxa_renovacao")
    private Double taxaRenovacao = 0.0;

    /**
     * Valor do seguro desportivo do estúdio, cobrado no 1º pagamento da
     * inscrição/renovação a quem escolhe o seguro do estúdio (guardado no aluno
     * como "Associação"; não a quem tem seguro próprio). 0 = não cobrado.
     */
    @Column(name = "valor_seguro")
    private Double valorSeguro = 0.0;

    /** Valor guardado no aluno para o seguro do próprio estúdio (mostrado com o nome do estúdio). */
    public static final String SEGURO_ESTUDIO = "Associação";
    /** Todas as opções de seguro desportivo, pela ordem em que são mostradas. */
    public static final java.util.List<String> SEGUROS = java.util.List.of(SEGURO_ESTUDIO, "Próprio", "Outro");

    /**
     * Opções de seguro que o estúdio aceita (CSV de {@link #SEGUROS}). Vazio =
     * seguro do estúdio ou próprio. Com uma só opção, fica escolhida à partida.
     */
    @Column(name = "seguros_permitidos")
    private String segurosPermitidos;

    // =====================================================
    // IDIOMAS DO FORMULÁRIO PÚBLICO (por estúdio)
    // =====================================================

    /**
     * Idiomas disponíveis no formulário público — lista separada por vírgulas
     * dos valores de Idioma. Nulo ou vazio = apenas Português (ao contrário do
     * padrão "vazio = todos" de modulosAtivos/camposAluno: um estúdio não deve
     * expor EN/FR sem configuração explícita).
     */
    @Column(name = "idiomas_disponiveis")
    private String idiomasDisponiveis;

    // =====================================================
    // CONFIGURAÇÕES FINANCEIRAS (por estúdio)
    // =====================================================

    /** Email de quem cria transferências */
    @Column(name = "email_criador_transferencias")
    private String emailCriadorTransferencias;

    /** Email do primeiro assinante de transferências */
    @Column(name = "email_assinante1")
    private String emailAssinante1;

    /** Email do segundo assinante de transferências */
    @Column(name = "email_assinante2")
    private String emailAssinante2;

    // =====================================================
    // INTEGRAÇÕES (por estúdio)
    // =====================================================

    /** Chave API Vendus para faturação */
    @Column(name = "vendus_api_key")
    private String vendusApiKey;

    /**
     * Ligação Mollie → Vendus: quando um pagamento online (Mollie) fica confirmado, emite
     * logo uma Fatura-Recibo no Vendus (criando o cliente se não existir) e o Vendus envia-a
     * por email. Desligado por omissão; requer {@link #vendusApiKey}.
     */
    @Column(name = "vendus_recibo_mollie")
    private Boolean vendusReciboMollie = false;

    /** Quando a ligação foi ativada: só se emitem recibos de pagamentos confirmados a partir daqui. */
    @Column(name = "vendus_recibo_desde")
    private java.time.LocalDateTime vendusReciboDesde;

    /** ID do método de pagamento Vendus a usar no recibo (ex.: "Mollie"/"Pagamento online"). Nulo = predefinido. */
    @Column(name = "vendus_metodo_pagamento_id", length = 30)
    private String vendusMetodoPagamentoId;

    /** ID da caixa (register) Vendus onde são emitidos os documentos. Nulo = a da chave API. */
    @Column(name = "vendus_register_id", length = 30)
    private String vendusRegisterId;

    /** Taxa de IVA das linhas (NOR/INT/RED/ISE). Nulo = a predefinida da conta Vendus. */
    @Column(name = "vendus_taxa", length = 5)
    private String vendusTaxa;

    /** Código de isenção de IVA (ex.: M07, M10) quando {@link #vendusTaxa} = ISE. */
    @Column(name = "vendus_isencao", length = 5)
    private String vendusIsencao;

    /** Modo de testes do Vendus: documentos sem validade fiscal (para validar a ligação). */
    @Column(name = "vendus_modo_testes")
    private Boolean vendusModoTestes = false;

    /**
     * Documentos Vendus das mensalidades marcadas à mão: {@code true} = Fatura ao passar a
     * Faturado e Recibo ao passar a Pago; {@code false} (por omissão) = só Fatura-Recibo ao
     * passar a Pago.
     */
    @Column(name = "vendus_fatura_antes_recibo")
    private Boolean vendusFaturaAntesRecibo = false;

    /** Chave API Mollie para pagamentos online (inscrições, renovações, mensalidades, aulas avulso). Nulo = Mollie desligado, cai em "pagar no estúdio". */
    @Column(name = "mollie_api_key")
    private String mollieApiKey;

    /**
     * Programa de faturação usado por este estúdio: {@code VENDUS} (por omissão,
     * comportamento inalterado - continua a depender só de {@link #vendusApiKey}) ou
     * {@code TOCONLINE}. Guardado como String (mesmo padrão de {@link #tipoRemuneracaoProf}).
     */
    @Column(name = "programa_faturacao")
    private String programaFaturacao = "VENDUS";

    /**
     * Credenciais OAuth2 do TOCOnline. client_id/client_secret são gerados pelo
     * próprio estúdio no TOCOnline ("Empresa > Dados API", convidando o "CoreoFlow"
     * como integrador) e colados aqui pelo superadmin; access/refresh token são
     * obtidos automaticamente pelo fluxo "Ligar ao TOCOnline" (authorization_code)
     * e renovados pelo TocOnlineApiService antes de expirarem.
     */
    @Column(name = "toconline_client_id")
    private String tocOnlineClientId;

    @Column(name = "toconline_client_secret")
    private String tocOnlineClientSecret;

    @Column(name = "toconline_access_token", length = 1000)
    private String tocOnlineAccessToken;

    @Column(name = "toconline_refresh_token", length = 1000)
    private String tocOnlineRefreshToken;

    @Column(name = "toconline_token_expira_em")
    private java.time.LocalDateTime tocOnlineTokenExpiraEm;

    // =====================================================
    // AULAS AVULSO / CHECKIN (por estúdio)
    // =====================================================

    /** Minutos antes do início da aula em que o checkin já fica disponível. */
    @Column(name = "checkin_janela_antes_min")
    private Integer checkinJanelaAntesMin = 5;

    /** Minutos depois do início da aula até o checkin deixar de estar disponível. */
    @Column(name = "checkin_janela_depois_min")
    private Integer checkinJanelaDepoisMin = 15;

    // =====================================================
    // GETTERS & SETTERS
    // =====================================================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }

    public String getEmailContacto() { return emailContacto; }
    public void setEmailContacto(String emailContacto) { this.emailContacto = emailContacto; }

    public String getCorPrimaria() { return corPrimaria; }
    public void setCorPrimaria(String corPrimaria) { this.corPrimaria = corPrimaria; }

    public String getCorSecundaria() { return corSecundaria; }
    public void setCorSecundaria(String corSecundaria) { this.corSecundaria = corSecundaria; }

    public String getLogoPath() { return logoPath; }
    public void setLogoPath(String logoPath) { this.logoPath = logoPath; }

    public boolean isAtivo() { return Boolean.TRUE.equals(ativo); }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    /** Desligado por defeito: só envia quando o SUPERADMIN autoriza explicitamente (nulo/false = não envia). */
    public boolean isEnviarEmails() { return Boolean.TRUE.equals(enviarEmails); }
    public void setEnviarEmails(boolean enviarEmails) { this.enviarEmails = enviarEmails; }

    public Double getMensalidadeCrianca1x() { return mensalidadeCrianca1x; }
    public void setMensalidadeCrianca1x(Double v) { this.mensalidadeCrianca1x = v; }

    public Double getMensalidadeCrianca2x() { return mensalidadeCrianca2x; }
    public void setMensalidadeCrianca2x(Double v) { this.mensalidadeCrianca2x = v; }

    public Double getMensalidadeAdulto1x() { return mensalidadeAdulto1x; }
    public void setMensalidadeAdulto1x(Double v) { this.mensalidadeAdulto1x = v; }

    public Double getMensalidadeAdulto2x() { return mensalidadeAdulto2x; }
    public void setMensalidadeAdulto2x(Double v) { this.mensalidadeAdulto2x = v; }

    public Double getMensalidadeNaoSocioAdicional() { return mensalidadeNaoSocioAdicional; }
    public void setMensalidadeNaoSocioAdicional(Double v) { this.mensalidadeNaoSocioAdicional = v; }

    public String getModeloPrecario() { return modeloPrecario; }
    public void setModeloPrecario(String modeloPrecario) { this.modeloPrecario = modeloPrecario; }
    public boolean isModeloHorasSemana() { return "HORAS_SEMANA".equals(modeloPrecario); }
    public boolean isModeloModalidades() { return "MODALIDADES".equals(modeloPrecario); }
    /** Modelos em que a mensalidade do mês é um pacote único repartido pelas turmas do aluno. */
    public boolean isModeloPacote() { return isModeloHorasSemana() || isModeloModalidades(); }

    public Double getTabelaModAulaFixa() { return tabelaModAulaFixa; }
    public void setTabelaModAulaFixa(Double v) { this.tabelaModAulaFixa = v; }

    public Double getTabelaMod1() { return tabelaMod1; }
    public void setTabelaMod1(Double v) { this.tabelaMod1 = v; }

    public Double getTabelaMod2() { return tabelaMod2; }
    public void setTabelaMod2(Double v) { this.tabelaMod2 = v; }

    public Double getTabelaModLivre() { return tabelaModLivre; }
    public void setTabelaModLivre(Double v) { this.tabelaModLivre = v; }

    public Double getTabelaHoras1() { return tabelaHoras1; }
    public void setTabelaHoras1(Double v) { this.tabelaHoras1 = v; }

    public Double getTabelaHoras2() { return tabelaHoras2; }
    public void setTabelaHoras2(Double v) { this.tabelaHoras2 = v; }

    public Double getTabelaHoras3() { return tabelaHoras3; }
    public void setTabelaHoras3(Double v) { this.tabelaHoras3 = v; }

    public Double getTabelaHoras4() { return tabelaHoras4; }
    public void setTabelaHoras4(Double v) { this.tabelaHoras4 = v; }

    public Double getTabelaHoras5() { return tabelaHoras5; }
    public void setTabelaHoras5(Double v) { this.tabelaHoras5 = v; }

    public Double getTabelaHoras6Mais() { return tabelaHoras6Mais; }
    public void setTabelaHoras6Mais(Double v) { this.tabelaHoras6Mais = v; }

    public boolean isBonusProfessores() { return Boolean.TRUE.equals(bonusProfessores); }
    public void setBonusProfessores(Boolean v) { this.bonusProfessores = v; }

    public int getMetaBonusAlunos() { return metaBonusAlunos != null && metaBonusAlunos > 0 ? metaBonusAlunos : 20; }
    public void setMetaBonusAlunos(Integer v) { this.metaBonusAlunos = v; }

    public boolean isMeiaMensalidadeAutomatica() { return !Boolean.FALSE.equals(meiaMensalidadeAutomatica); }
    public void setMeiaMensalidadeAutomatica(Boolean v) { this.meiaMensalidadeAutomatica = v; }

    public boolean isPrimeiraMensalidadeGratis() { return Boolean.TRUE.equals(primeiraMensalidadeGratis); }
    public void setPrimeiraMensalidadeGratis(Boolean v) { this.primeiraMensalidadeGratis = v; }

    public Integer getDiaLimitePagamento() { return diaLimitePagamento; }
    public void setDiaLimitePagamento(Integer diaLimitePagamento) { this.diaLimitePagamento = diaLimitePagamento; }

    public Double getMultaAtrasoPercentagem() { return multaAtrasoPercentagem; }
    public void setMultaAtrasoPercentagem(Double multaAtrasoPercentagem) { this.multaAtrasoPercentagem = multaAtrasoPercentagem; }

    public Double getDescontoFamiliaresEuros() { return descontoFamiliaresEuros; }
    public void setDescontoFamiliaresEuros(Double v) { this.descontoFamiliaresEuros = v; }

    public Double getDescontoFamiliaresPercentagem() { return descontoFamiliaresPercentagem; }
    public void setDescontoFamiliaresPercentagem(Double v) { this.descontoFamiliaresPercentagem = v; }

    /** O estúdio tem desconto de familiares/irmãos configurado (em % ou em €). */
    public boolean temDescontoFamiliares() {
        return (descontoFamiliaresPercentagem != null && descontoFamiliaresPercentagem > 0)
                || (descontoFamiliaresEuros != null && descontoFamiliaresEuros > 0);
    }

    /** Descrição curta do desconto de familiares, ex. "10%" ou "5,00 €". */
    public String rotuloDescontoFamiliares() {
        if (descontoFamiliaresPercentagem != null && descontoFamiliaresPercentagem > 0) {
            double p = descontoFamiliaresPercentagem;
            return (p == Math.floor(p) ? String.valueOf((long) p) : String.valueOf(p)) + "%";
        }
        double e = descontoFamiliaresEuros != null ? descontoFamiliaresEuros : 0.0;
        return String.format(java.util.Locale.forLanguageTag("pt-PT"), "%.2f €", e);
    }

    public Double getDescontoDirecaoPercentagem() { return descontoDirecaoPercentagem; }
    public void setDescontoDirecaoPercentagem(Double v) { this.descontoDirecaoPercentagem = v; }

    public Double getDescontoMaisModalidadesPercentagem() { return descontoMaisModalidadesPercentagem; }
    public void setDescontoMaisModalidadesPercentagem(Double v) { this.descontoMaisModalidadesPercentagem = v; }

    public Double getDescontoMais65Percentagem() { return descontoMais65Percentagem; }
    public void setDescontoMais65Percentagem(Double v) { this.descontoMais65Percentagem = v; }

    public Double getTaxaInscricao() { return taxaInscricao; }
    public void setTaxaInscricao(Double v) { this.taxaInscricao = v; }
    public boolean isIsentarTaxaAlunosExistentes() { return Boolean.TRUE.equals(isentarTaxaAlunosExistentes); }
    public void setIsentarTaxaAlunosExistentes(Boolean v) { this.isentarTaxaAlunosExistentes = v; }

    public boolean isLembreteMensalidade() { return Boolean.TRUE.equals(lembreteMensalidade); }
    public void setLembreteMensalidade(Boolean v) { this.lembreteMensalidade = v; }

    public String getLembreteMensalidadeUltimoMes() { return lembreteMensalidadeUltimoMes; }
    public void setLembreteMensalidadeUltimoMes(String v) { this.lembreteMensalidadeUltimoMes = v; }

    public Double getTaxaRenovacao() { return taxaRenovacao; }
    public void setTaxaRenovacao(Double v) { this.taxaRenovacao = v; }

    public Double getValorSeguro() { return valorSeguro; }
    public void setValorSeguro(Double v) { this.valorSeguro = v; }

    public String getSegurosPermitidos() { return segurosPermitidos; }
    public void setSegurosPermitidos(String v) { this.segurosPermitidos = v; }

    public java.util.List<String> getListaSegurosPermitidos() {
        java.util.List<String> escolhidos = segurosPermitidos == null ? java.util.List.of()
                : java.util.Arrays.stream(segurosPermitidos.split(",")).map(String::trim).toList();
        java.util.List<String> lista = SEGUROS.stream().filter(escolhidos::contains).toList();
        return lista.isEmpty() ? java.util.List.of(SEGURO_ESTUDIO, "Próprio") : lista;
    }

    public void setListaSegurosPermitidos(java.util.Collection<String> seguros) {
        this.segurosPermitidos = SEGUROS.stream().filter(seguros::contains)
                .collect(java.util.stream.Collectors.joining(","));
    }

    /** Rótulo de uma opção de seguro: o seguro do estúdio aparece com o nome do estúdio. */
    public String rotuloSeguro(String seguro) {
        return SEGURO_ESTUDIO.equals(seguro) && nome != null ? nome : seguro;
    }

    public String getIdiomasDisponiveis() { return idiomasDisponiveis; }
    public void setIdiomasDisponiveis(String idiomasDisponiveis) { this.idiomasDisponiveis = idiomasDisponiveis; }

    /** Lista de idiomas ativos para este estúdio. Nulo/vazio = apenas PT. */
    public java.util.List<Idioma> getIdiomasDisponiveisList() {
        if (idiomasDisponiveis == null || idiomasDisponiveis.isBlank()) {
            return java.util.List.of(Idioma.PT);
        }
        java.util.List<Idioma> idiomas = new java.util.ArrayList<>();
        for (String i : idiomasDisponiveis.split(",")) {
            try {
                idiomas.add(Idioma.valueOf(i.trim()));
            } catch (IllegalArgumentException ignored) {
                // valor inválido no CSV, ignora
            }
        }
        return idiomas.isEmpty() ? java.util.List.of(Idioma.PT) : idiomas;
    }

    public String getEmailCriadorTransferencias() { return emailCriadorTransferencias; }
    public void setEmailCriadorTransferencias(String v) { this.emailCriadorTransferencias = v; }

    public String getEmailAssinante1() { return emailAssinante1; }
    public void setEmailAssinante1(String emailAssinante1) { this.emailAssinante1 = emailAssinante1; }

    public String getEmailAssinante2() { return emailAssinante2; }
    public void setEmailAssinante2(String emailAssinante2) { this.emailAssinante2 = emailAssinante2; }

    public String getVendusApiKey() { return vendusApiKey; }
    public void setVendusApiKey(String vendusApiKey) { this.vendusApiKey = vendusApiKey; }

    public boolean isVendusReciboMollie() { return Boolean.TRUE.equals(vendusReciboMollie); }
    public void setVendusReciboMollie(boolean v) { this.vendusReciboMollie = v; }
    /** Ligação Mollie → Vendus ativa e com chave Vendus (e programa de faturação Vendus). */
    public boolean isVendusReciboMollieAtivo() {
        return isVendusReciboMollie() && vendusApiKey != null && !vendusApiKey.isBlank()
                && !isProgramaFaturacaoTocOnline();
    }
    public java.time.LocalDateTime getVendusReciboDesde() { return vendusReciboDesde; }
    public void setVendusReciboDesde(java.time.LocalDateTime v) { this.vendusReciboDesde = v; }
    public String getVendusMetodoPagamentoId() { return vendusMetodoPagamentoId; }
    public void setVendusMetodoPagamentoId(String v) { this.vendusMetodoPagamentoId = v; }
    public String getVendusRegisterId() { return vendusRegisterId; }
    public void setVendusRegisterId(String v) { this.vendusRegisterId = v; }
    public String getVendusTaxa() { return vendusTaxa; }
    public void setVendusTaxa(String v) { this.vendusTaxa = v; }
    public String getVendusIsencao() { return vendusIsencao; }
    public void setVendusIsencao(String v) { this.vendusIsencao = v; }
    public boolean isVendusModoTestes() { return Boolean.TRUE.equals(vendusModoTestes); }
    public boolean isVendusFaturaAntesRecibo() { return Boolean.TRUE.equals(vendusFaturaAntesRecibo); }
    public void setVendusFaturaAntesRecibo(boolean v) { this.vendusFaturaAntesRecibo = v; }
    public void setVendusModoTestes(boolean v) { this.vendusModoTestes = v; }

    public String getMollieApiKey() { return mollieApiKey; }
    public void setMollieApiKey(String mollieApiKey) { this.mollieApiKey = mollieApiKey; }
    public boolean isMollieAtivo() { return mollieApiKey != null && !mollieApiKey.isBlank(); }

    public String getProgramaFaturacao() { return programaFaturacao; }
    public void setProgramaFaturacao(String programaFaturacao) { this.programaFaturacao = programaFaturacao; }
    public boolean isProgramaFaturacaoTocOnline() { return "TOCONLINE".equals(programaFaturacao); }

    public String getTocOnlineClientId() { return tocOnlineClientId; }
    public void setTocOnlineClientId(String tocOnlineClientId) { this.tocOnlineClientId = tocOnlineClientId; }

    public String getTocOnlineClientSecret() { return tocOnlineClientSecret; }
    public void setTocOnlineClientSecret(String tocOnlineClientSecret) { this.tocOnlineClientSecret = tocOnlineClientSecret; }

    public String getTocOnlineAccessToken() { return tocOnlineAccessToken; }
    public void setTocOnlineAccessToken(String tocOnlineAccessToken) { this.tocOnlineAccessToken = tocOnlineAccessToken; }

    public String getTocOnlineRefreshToken() { return tocOnlineRefreshToken; }
    public void setTocOnlineRefreshToken(String tocOnlineRefreshToken) { this.tocOnlineRefreshToken = tocOnlineRefreshToken; }

    public java.time.LocalDateTime getTocOnlineTokenExpiraEm() { return tocOnlineTokenExpiraEm; }
    public void setTocOnlineTokenExpiraEm(java.time.LocalDateTime tocOnlineTokenExpiraEm) { this.tocOnlineTokenExpiraEm = tocOnlineTokenExpiraEm; }

    public boolean isTocOnlineLigado() { return tocOnlineRefreshToken != null && !tocOnlineRefreshToken.isBlank(); }

    public Integer getCheckinJanelaAntesMin() { return checkinJanelaAntesMin != null ? checkinJanelaAntesMin : 5; }
    public void setCheckinJanelaAntesMin(Integer checkinJanelaAntesMin) { this.checkinJanelaAntesMin = checkinJanelaAntesMin; }

    public Integer getCheckinJanelaDepoisMin() { return checkinJanelaDepoisMin != null ? checkinJanelaDepoisMin : 15; }
    public void setCheckinJanelaDepoisMin(Integer checkinJanelaDepoisMin) { this.checkinJanelaDepoisMin = checkinJanelaDepoisMin; }

    public PlanoSubscricao getPlano() { return plano; }
    public boolean isBillingAnual() { return "ANUAL".equals(billingPeriodicidade); }
    public String getBillingPeriodicidade() { return billingPeriodicidade == null ? "MENSAL" : billingPeriodicidade; }
    public void setBillingPeriodicidade(String v) { this.billingPeriodicidade = v; }
    public Double getBillingValor() { return billingValor; }
    public void setBillingValor(Double v) { this.billingValor = v; }
    public java.time.LocalDate getBillingInicio() { return billingInicio; }
    public void setBillingInicio(java.time.LocalDate v) { this.billingInicio = v; }
    public boolean isBillingNecessitaRecibo() { return Boolean.TRUE.equals(billingNecessitaRecibo); }
    public void setBillingNecessitaRecibo(boolean v) { this.billingNecessitaRecibo = v; }
    public String getBillingNif() { return billingNif; }
    public void setBillingNif(String v) { this.billingNif = v; }
    public String getBillingNotas() { return billingNotas; }
    public void setBillingNotas(String v) { this.billingNotas = v; }
    public boolean isBillingBloqueioAuto() { return Boolean.TRUE.equals(billingBloqueioAuto); }
    public void setBillingBloqueioAuto(Boolean v) { this.billingBloqueioAuto = v; }
    public java.time.LocalDate getBillingDesbloqueadoAte() { return billingDesbloqueadoAte; }
    public void setBillingDesbloqueadoAte(java.time.LocalDate v) { this.billingDesbloqueadoAte = v; }
    public void setPlano(PlanoSubscricao plano) { this.plano = plano; }

    /**
     * Passa a usar os módulos incluídos no plano (se o plano os definir).
     * Devolve true se os módulos mudaram.
     */
    public boolean aplicarModulosDoPlano() {
        if (plano == null || plano.getModulosIncluidos() == null || plano.getModulosIncluidos().isBlank()) return false;
        if (plano.getModulosIncluidos().equals(modulosAtivos)) return false;
        modulosAtivos = plano.getModulosIncluidos();
        return true;
    }

    public String getModulosAtivos() { return modulosAtivos; }
    public void setModulosAtivos(String modulosAtivos) { this.modulosAtivos = modulosAtivos; }

    public String getCamposAluno() { return camposAluno; }
    public void setCamposAluno(String camposAluno) { this.camposAluno = camposAluno; }

    public String getDashboardCardsAtivos() { return dashboardCardsAtivos; }
    public void setDashboardCardsAtivos(String dashboardCardsAtivos) { this.dashboardCardsAtivos = dashboardCardsAtivos; }

    public boolean isFaturacaoAutomatica() { return Boolean.TRUE.equals(faturacaoAutomatica); }
    public void setFaturacaoAutomatica(boolean faturacaoAutomatica) { this.faturacaoAutomatica = faturacaoAutomatica; }

    public String getTipoRemuneracaoProf() { return tipoRemuneracaoProf; }
    public void setTipoRemuneracaoProf(String tipoRemuneracaoProf) { this.tipoRemuneracaoProf = tipoRemuneracaoProf; }

    public Double getValorRemuneracaoProf() { return valorRemuneracaoProf; }
    public void setValorRemuneracaoProf(Double valorRemuneracaoProf) { this.valorRemuneracaoProf = valorRemuneracaoProf; }

    public Double getValorHoraEnsaioProf() { return valorHoraEnsaioProf; }
    public void setValorHoraEnsaioProf(Double v) { this.valorHoraEnsaioProf = v; }

    public Double getValorHoraPrivadaProf() { return valorHoraPrivadaProf; }
    public void setValorHoraPrivadaProf(Double v) { this.valorHoraPrivadaProf = v; }

    public Double getPercProf1x() { return percProf1x; }
    public void setPercProf1x(Double v) { this.percProf1x = v; }

    public Double getPercProf2x() { return percProf2x; }
    public void setPercProf2x(Double v) { this.percProf2x = v; }

    public Double getPercProf3x() { return percProf3x; }
    public void setPercProf3x(Double v) { this.percProf3x = v; }

    public Double getPercProfOutras() { return percProfOutras; }
    public void setPercProfOutras(Double v) { this.percProfOutras = v; }

    /** Verifica se um campo do aluno está ativo. Nulo/vazio = todos ativos. */
    public boolean hasCampo(CampoAluno campo) {
        if (camposAluno == null || camposAluno.isBlank()) return true;
        for (String c : camposAluno.split(",")) {
            if (c.trim().equals(campo.name())) return true;
        }
        return false;
    }

    /**
     * Verifica se um módulo está ativo para este estúdio.
     * Se modulosAtivos for nulo/vazio, todos os módulos estão ativos (retrocompatibilidade).
     */
    public boolean hasModulo(StudioModulo modulo) {
        if (modulosAtivos == null || modulosAtivos.isBlank()) return true;
        for (String m : modulosAtivos.split(",")) {
            if (m.trim().equals(modulo.name())) return true;
        }
        return false;
    }

    /** Verifica se um card do Dashboard está ativo. Nulo/vazio = todos ativos (retrocompatibilidade). */
    public boolean hasDashboardCard(DashboardCard card) {
        if (dashboardCardsAtivos == null || dashboardCardsAtivos.isBlank()) return true;
        for (String c : dashboardCardsAtivos.split(",")) {
            if (c.trim().equals(card.name())) return true;
        }
        return false;
    }

    @Override
    public String toString() { return nome + " (" + slug + ")"; }
}
