package pt.studioflow.view;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.server.StreamResource;

import pt.studioflow.model.Studio;
import pt.studioflow.service.ReciboVendusService;

/**
 * Ligação que abre (noutro separador) o PDF de um documento Vendus. O PDF só é pedido ao Vendus
 * quando se clica; se falhar, mostra-se a mensagem de erro em texto.
 */
final class VendusPdf {

    private VendusPdf() {}

    static Anchor link(ReciboVendusService service, Studio studio, String referencia, String numero) {
        return link(service, studio, () -> referencia, numero);
    }

    /** {@code referencia} só é calculada quando se abre o documento. */
    static Anchor link(ReciboVendusService service, Studio studio,
            java.util.function.Supplier<String> referencia, String numero) {
        String nome = (numero != null ? numero : "documento").replaceAll("[^A-Za-z0-9._-]+", "_") + ".pdf";
        Conteudo conteudo = new Conteudo(service, studio, referencia);
        StreamResource recurso = new StreamResource(nome, conteudo::abrir);
        recurso.setContentTypeResolver((r, ctx) -> conteudo.tipo());
        recurso.setCacheTime(0);

        Icon icone = VaadinIcon.FILE_TEXT_O.create();
        icone.setSize("var(--lumo-icon-size-s)");
        Anchor a = new Anchor(recurso, "");
        a.add(icone);
        a.setTarget("_blank");
        a.getElement().setAttribute("title", "Ver " + (numero != null ? numero : "documento") + " (PDF)");
        a.getElement().setAttribute("aria-label", "Ver " + (numero != null ? numero : "documento") + " em PDF");
        a.getStyle().set("display", "inline-flex").set("align-items", "center")
                .set("padding", "var(--lumo-space-xs)").set("color", "var(--lumo-primary-text-color)");
        return a;
    }

    /** Pede o PDF uma vez (o tipo de conteúdo depende de ter corrido bem). */
    private static final class Conteudo {
        private final ReciboVendusService service;
        private final Studio studio;
        private final java.util.function.Supplier<String> referencia;
        private byte[] pdf;
        private String erro;

        Conteudo(ReciboVendusService service, Studio studio, java.util.function.Supplier<String> referencia) {
            this.service = service;
            this.studio = studio;
            this.referencia = referencia;
        }

        private synchronized void carregar() {
            if (pdf != null || erro != null) return;
            try {
                pdf = service.pdf(studio, referencia.get());
                erro = null;
            } catch (Exception e) {
                erro = "Não foi possível obter o documento do Vendus: "
                        + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            }
        }

        synchronized String tipo() {
            carregar();
            return pdf != null ? "application/pdf" : "text/plain; charset=UTF-8";
        }

        synchronized ByteArrayInputStream abrir() {
            carregar();
            byte[] b = pdf != null ? pdf : erro.getBytes(StandardCharsets.UTF_8);
            if (pdf == null) erro = null; // próxima abertura volta a tentar
            return new ByteArrayInputStream(b);
        }
    }
}
