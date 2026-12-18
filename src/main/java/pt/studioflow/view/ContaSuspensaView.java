package pt.studioflow.view;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.PermitAll;
import pt.studioflow.config.TenantContext;
import pt.studioflow.service.AvisoPagamentoEstudioService;
import pt.studioflow.service.AvisoPagamentoEstudioService.SituacaoConta;
import pt.studioflow.util.DataUtil;

import org.springframework.security.core.context.SecurityContextHolder;

/** Página para onde a equipa de um estúdio suspenso por falta de pagamento é enviada. */
@Route(value = "conta-suspensa", layout = MainLayout.class)
@PageTitle("Acesso suspenso | CoreoFlow")
@PermitAll
public class ContaSuspensaView extends VerticalLayout {

    public ContaSuspensaView(AvisoPagamentoEstudioService billing) {
        addClassName("cf-page");
        setAlignItems(FlexComponent.Alignment.CENTER);
        setJustifyContentMode(FlexComponent.JustifyContentMode.CENTER);
        setSizeFull();

        SituacaoConta sc = billing.situacaoConta(TenantContext.getCurrentStudio());
        boolean admin = SecurityContextHolder.getContext().getAuthentication() != null
                && SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        VerticalLayout card = new VerticalLayout();
        card.addClassName("cf-card");
        card.setMaxWidth("560px");
        card.setAlignItems(FlexComponent.Alignment.CENTER);
        card.getStyle().set("text-align", "center").set("padding", "32px");

        var icone = VaadinIcon.LOCK.create();
        icone.setSize("40px");
        icone.setColor("var(--lumo-error-color)");
        H2 titulo = new H2(sc.suspensa() ? "Acesso suspenso" : "Acesso reposto");
        titulo.getStyle().set("margin", "8px 0");
        card.add(icone, titulo);

        if (!sc.suspensa()) {
            card.add(new Paragraph("A conta do estúdio está regularizada. Obrigado!"));
            Button entrar = new Button("Continuar", e -> getUI().ifPresent(ui -> ui.navigate("")));
            entrar.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            card.add(entrar);
        } else {
            var f = sc.fatura();
            card.add(new Paragraph("O acesso ao CoreoFlow está suspenso porque a fatura da subscrição de "
                    + AvisoPagamentoEstudioService.descricaoPeriodo(f)
                    + String.format(" (%.2f €)", f.getValor()) + " está em atraso há " + sc.diasAtraso()
                    + " dias (prazo: " + DataUtil.formatar(f.getDataVencimento()) + ")."));
            if (admin) {
                card.add(new Paragraph("Assim que enviar o comprovativo de pagamento, o acesso é reposto de imediato."));
                Button subscricao = new Button("Pagar e enviar comprovativo", VaadinIcon.UPLOAD.create(),
                        e -> getUI().ifPresent(ui -> ui.navigate(SubscricaoEstudioView.class)));
                subscricao.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                card.add(subscricao);
            } else {
                card.add(new Paragraph("Fale com a direção do estúdio para regularizar a situação."));
            }
            Paragraph ajuda = new Paragraph("Dúvidas? Responda ao email do aviso de pagamento.");
            ajuda.getStyle().set("font-size", "13px").set("color", "var(--cf-text-tertiary)");
            card.add(ajuda);
        }
        add(card);
    }
}
