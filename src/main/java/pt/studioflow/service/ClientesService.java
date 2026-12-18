package pt.studioflow.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import pt.studioflow.model.RegistoAuditoria.Tipo;
import pt.studioflow.model.Studio;
import pt.studioflow.repository.AlunoRepository;
import pt.studioflow.repository.MensalidadeRepository;
import pt.studioflow.repository.ModalidadeRepository;
import pt.studioflow.repository.PresencaRepository;
import pt.studioflow.repository.ProfessorRepository;
import pt.studioflow.repository.RegistoAuditoriaRepository;
import pt.studioflow.repository.StudioRepository;
import pt.studioflow.repository.TurmaRepository;

/**
 * Sucesso dos clientes (estúdios): quanto usam a app (score de envolvimento a partir
 * da auditoria dos últimos 30 dias) e em que ponto está o arranque (onboarding).
 */
@Service
public class ClientesService {

    private static final ZoneId LISBOA = ZoneId.of("Europe/Lisbon");

    public enum Nivel {
        SAUDAVEL("Saudável", "success"), ATENCAO("Atenção", "warning"), RISCO("Em risco", "error");
        private final String label;
        private final String tom;
        Nivel(String label, String tom) { this.label = label; this.tom = tom; }
        public String getLabel() { return label; }
        public String getTom() { return tom; }
    }

    public record Passo(String nome, boolean feito) { }

    public record Cliente(Studio studio, int score, Nivel nivel, LocalDateTime ultimaAtividade,
                          long logins30, long alteracoes30, long alunosNovos30, long alunosAtivos,
                          List<Passo> onboarding) {
        public long passosFeitos() { return onboarding.stream().filter(Passo::feito).count(); }
        public boolean onboardingCompleto() { return passosFeitos() == onboarding.size(); }
        public Long diasSemAtividade() {
            return ultimaAtividade == null ? null
                    : ChronoUnit.DAYS.between(ultimaAtividade.toLocalDate(), LocalDate.now(LISBOA));
        }
        public List<String> emFalta() {
            return onboarding.stream().filter(p -> !p.feito()).map(Passo::nome).toList();
        }
    }

    private final StudioRepository studioRepo;
    private final RegistoAuditoriaRepository auditoriaRepo;
    private final AlunoRepository alunoRepo;
    private final TurmaRepository turmaRepo;
    private final ProfessorRepository professorRepo;
    private final ModalidadeRepository modalidadeRepo;
    private final MensalidadeRepository mensalidadeRepo;
    private final PresencaRepository presencaRepo;

    public ClientesService(StudioRepository studioRepo, RegistoAuditoriaRepository auditoriaRepo,
                           AlunoRepository alunoRepo, TurmaRepository turmaRepo, ProfessorRepository professorRepo,
                           ModalidadeRepository modalidadeRepo, MensalidadeRepository mensalidadeRepo,
                           PresencaRepository presencaRepo) {
        this.studioRepo = studioRepo;
        this.auditoriaRepo = auditoriaRepo;
        this.alunoRepo = alunoRepo;
        this.turmaRepo = turmaRepo;
        this.professorRepo = professorRepo;
        this.modalidadeRepo = modalidadeRepo;
        this.mensalidadeRepo = mensalidadeRepo;
        this.presencaRepo = presencaRepo;
    }

    /** Todos os estúdios ativos, do maior risco para o mais saudável. */
    public List<Cliente> clientes() {
        LocalDate hoje = LocalDate.now(LISBOA);
        Map<Long, long[]> atividade = new HashMap<>(); // [logins, alteracoes]
        for (Object[] r : auditoriaRepo.atividadePorEstudio(hoje.minusDays(30).atStartOfDay())) {
            long[] a = atividade.computeIfAbsent((Long) r[0], k -> new long[2]);
            Tipo tipo = (Tipo) r[1];
            long n = ((Number) r[2]).longValue();
            if (tipo == Tipo.LOGIN) a[0] += n;
            if (tipo == Tipo.CRIACAO || tipo == Tipo.ALTERACAO || tipo == Tipo.REMOCAO) a[1] += n;
        }
        Map<Long, LocalDateTime> ultima = new HashMap<>();
        for (Object[] r : auditoriaRepo.ultimaAtividadePorEstudio()) ultima.put((Long) r[0], (LocalDateTime) r[1]);

        List<Cliente> lista = new ArrayList<>();
        for (Studio s : studioRepo.findAll()) {
            if (!s.isAtivo()) continue;
            long[] a = atividade.getOrDefault(s.getId(), new long[2]);
            var alunos = alunoRepo.findAllByStudio(s);
            long novos = alunos.stream().filter(al -> al.getDataInscricao() != null
                    && !al.getDataInscricao().isBefore(hoje.minusDays(30))).count();
            long ativos = alunos.stream().filter(al -> al.getStatus() == pt.studioflow.model.Aluno.AlunoStatus.ATIVO).count();
            LocalDateTime ult = ultima.get(s.getId());
            int score = score(ult, a[0], a[1], novos, hoje);
            List<Passo> passos = List.of(
                    new Passo("Email de contacto", s.getEmailContacto() != null && !s.getEmailContacto().isBlank()),
                    new Passo("Logótipo", s.getLogoPath() != null && !s.getLogoPath().isBlank()),
                    new Passo("Modalidades / preçário", modalidadeRepo.countByStudio(s) > 0),
                    new Passo("Turmas", turmaRepo.countByStudio(s) > 0),
                    new Passo("Professores", professorRepo.countByStudio(s) > 0),
                    new Passo("Alunos", !alunos.isEmpty()),
                    new Passo("Primeira mensalidade", mensalidadeRepo.countByStudio(s) > 0),
                    new Passo("Primeiras presenças", presencaRepo.countByTurmaStudio(s) > 0));
            lista.add(new Cliente(s, score, nivel(score), ult, a[0], a[1], novos, ativos, passos));
        }
        lista.sort(Comparator.comparingInt(Cliente::score)
                .thenComparing(c -> c.studio().getNome(), String.CASE_INSENSITIVE_ORDER));
        return lista;
    }

    /**
     * 0–100: atividade recente (40), logins nos últimos 30 dias (25; 20+ = máximo),
     * alterações de dados (25; 100+ = máximo) e alunos novos (10; 2+ = máximo).
     */
    static int score(LocalDateTime ultima, long logins, long alteracoes, long alunosNovos, LocalDate hoje) {
        int recencia = 0;
        if (ultima != null) {
            long dias = ChronoUnit.DAYS.between(ultima.toLocalDate(), hoje);
            recencia = dias <= 2 ? 40 : dias <= 7 ? 30 : dias <= 14 ? 15 : dias <= 30 ? 5 : 0;
        }
        int pLogins = (int) Math.min(25, logins * 25 / 20);
        int pDados = (int) Math.min(25, alteracoes * 25 / 100);
        int pNovos = (int) Math.min(10, alunosNovos * 5);
        return recencia + pLogins + pDados + pNovos;
    }

    static Nivel nivel(int score) {
        return score >= 60 ? Nivel.SAUDAVEL : score >= 30 ? Nivel.ATENCAO : Nivel.RISCO;
    }
}
