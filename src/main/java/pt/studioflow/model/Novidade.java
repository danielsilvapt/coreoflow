package pt.studioflow.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Novidade da plataforma (funcionalidade/melhoria) ou comunicado aos estúdios, escrita
 * pelo superadmin. Pode ser enviada por email aos estúdios.
 *
 * <p>Texto: parágrafos separados por linha em branco; linhas começadas por "- " são
 * pontos de lista; **texto** fica a negrito.
 */
@Entity
@Table(name = "novidade")
public class Novidade {

    public enum Tipo { NOVIDADE, COMUNICADO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String titulo;

    @Column(columnDefinition = "TEXT")
    private String texto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Tipo tipo = Tipo.NOVIDADE;

    @Column(name = "criada_em", nullable = false)
    private LocalDateTime criadaEm = LocalDateTime.now();

    /** Quando foi enviada aos estúdios (nulo = rascunho). */
    @Column(name = "enviada_em")
    private LocalDateTime enviadaEm;

    /** A quantos estúdios foi enviada no último envio. */
    @Column(name = "enviada_para")
    private Integer enviadaPara;

    /** Ids dos estúdios a quem foi enviada (separados por vírgula), para a mostrar também na app. */
    @Column(name = "estudios_ids", columnDefinition = "TEXT")
    private String estudiosIds;

    public String getEstudiosIds() { return estudiosIds; }
    public void setEstudiosIds(String v) { this.estudiosIds = v; }

    /** Se foi enviada a este estúdio. */
    public boolean enviadaAo(Long studioId) {
        if (estudiosIds == null || studioId == null) return false;
        for (String id : estudiosIds.split(",")) if (id.trim().equals(String.valueOf(studioId))) return true;
        return false;
    }

    public Long getId() { return id; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getTexto() { return texto; }
    public void setTexto(String texto) { this.texto = texto; }
    public Tipo getTipo() { return tipo; }
    public void setTipo(Tipo tipo) { this.tipo = tipo; }
    public LocalDateTime getCriadaEm() { return criadaEm; }
    public void setCriadaEm(LocalDateTime criadaEm) { this.criadaEm = criadaEm; }
    public LocalDateTime getEnviadaEm() { return enviadaEm; }
    public void setEnviadaEm(LocalDateTime enviadaEm) { this.enviadaEm = enviadaEm; }
    public Integer getEnviadaPara() { return enviadaPara; }
    public void setEnviadaPara(Integer enviadaPara) { this.enviadaPara = enviadaPara; }
}
