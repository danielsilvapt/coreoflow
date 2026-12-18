package pt.studioflow.service;

import java.util.Comparator;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;

import com.vaadin.flow.server.VaadinSession;

import pt.studioflow.config.TenantContext;
import pt.studioflow.model.RegistoAuditoria;
import pt.studioflow.model.Studio;
import pt.studioflow.model.User;
import pt.studioflow.repository.UserRepository;

/**
 * "Ver como o estúdio": o superadmin passa a navegar com a conta de um admin do
 * estúdio (as mesmas permissões e dados que ele vê) e volta ao superadmin quando
 * quiser. A autenticação original fica guardada na sessão; entrar e sair ficam na
 * auditoria e as ações feitas entretanto ficam registadas como "admin (por superadmin)".
 */
@Service
public class ImpersonacaoService {

    private static final String ORIGINAL = "cf.verComo.original";
    private static final String SUPERADMIN = "cf.verComo.superadmin";
    private static final String ESTUDIO = "cf.verComo.estudio";

    private final UserRepository userRepository;
    private final CustomUserDetailsService userDetailsService;
    private final AuditoriaService auditoriaService;

    public ImpersonacaoService(UserRepository userRepository, CustomUserDetailsService userDetailsService,
                               AuditoriaService auditoriaService) {
        this.userRepository = userRepository;
        this.userDetailsService = userDetailsService;
        this.auditoriaService = auditoriaService;
    }

    /** Nome do superadmin que está a ver como um estúdio, ou null. */
    public static String superadminAtual() {
        try {
            VaadinSession s = VaadinSession.getCurrent();
            return s != null ? (String) s.getAttribute(SUPERADMIN) : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean ativo() {
        return superadminAtual() != null;
    }

    /** Nome do estúdio que o superadmin está a ver. */
    public static String estudioAtual() {
        VaadinSession s = VaadinSession.getCurrent();
        return s != null ? (String) s.getAttribute(ESTUDIO) : null;
    }

    /** Admin do estúdio usado para "ver como" (o primeiro ADMIN por id), se houver. */
    public java.util.Optional<User> adminDoEstudio(Studio studio) {
        return userRepository.findAllByStudio(studio).stream()
                .filter(u -> "ADMIN".equals(u.getRole()))
                .min(Comparator.comparing(User::getId));
    }

    public void entrar(Studio studio) {
        Authentication atual = SecurityContextHolder.getContext().getAuthentication();
        if (atual == null || atual.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_SUPERADMIN"))) {
            throw new IllegalStateException("Só o superadmin pode ver como um estúdio.");
        }
        if (ativo()) throw new IllegalStateException("Já está a ver como um estúdio.");
        if (!studio.isAtivo()) throw new IllegalStateException("O estúdio está inativo.");
        User admin = adminDoEstudio(studio)
                .orElseThrow(() -> new IllegalStateException("O estúdio " + studio.getNome() + " não tem nenhum admin."));
        UserDetails ud = userDetailsService.loadUserByUsername(studio.getSlug() + CustomUserDetailsService.TENANT_SEPARATOR
                + admin.getUsername());

        auditoriaService.registarDados(RegistoAuditoria.Tipo.ALTERACAO, "VerComo", String.valueOf(studio.getId()),
                "Superadmin " + atual.getName() + " entrou como " + admin.getUsername() + " (admin de " + studio.getNome() + ")",
                studio.getId());

        VaadinSession sessao = VaadinSession.getCurrent();
        sessao.setAttribute(ORIGINAL, atual);
        sessao.setAttribute(SUPERADMIN, atual.getName());
        sessao.setAttribute(ESTUDIO, studio.getNome());
        trocar(new UsernamePasswordAuthenticationToken(ud, null, ud.getAuthorities()));
        TenantContext.setCurrentStudio(studio);
    }

    public void sair() {
        VaadinSession sessao = VaadinSession.getCurrent();
        if (sessao == null) return;
        Authentication original = (Authentication) sessao.getAttribute(ORIGINAL);
        if (original == null) return;
        String estudio = estudioAtual();
        Studio studio = TenantContext.getCurrentStudio();
        sessao.setAttribute(ORIGINAL, null);
        sessao.setAttribute(SUPERADMIN, null);
        sessao.setAttribute(ESTUDIO, null);
        trocar(original);
        TenantContext.clear();
        auditoriaService.registarDados(RegistoAuditoria.Tipo.ALTERACAO, "VerComo",
                studio != null ? String.valueOf(studio.getId()) : null,
                "Superadmin " + original.getName() + " saiu de " + estudio, studio != null ? studio.getId() : null);
    }

    private static void trocar(Authentication auth) {
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
        VaadinSession.getCurrent().getSession()
                .setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, ctx);
    }
}
