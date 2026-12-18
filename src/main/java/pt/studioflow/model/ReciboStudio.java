package pt.studioflow.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Ficheiro do recibo da subscrição de uma fatura de estúdio, carregado pelo superadmin
 * e enviado em anexo com o aviso de pagamento. Fica numa tabela à parte para que as
 * listas de faturas não carreguem os ficheiros.
 */
@Entity
@Table(name = "recibo_studio")
public class ReciboStudio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fatura_id", nullable = false, unique = true)
    private FaturaStudio fatura;

    @Column(name = "nome_ficheiro", nullable = false)
    private String nomeFicheiro;

    @Column(name = "tipo")
    private String tipo;

    @Lob
    @Column(name = "dados", nullable = false, columnDefinition = "LONGBLOB")
    private byte[] dados;

    @Column(name = "carregado_em", nullable = false)
    private LocalDateTime carregadoEm;

    public Long getId() { return id; }
    public FaturaStudio getFatura() { return fatura; }
    public void setFatura(FaturaStudio fatura) { this.fatura = fatura; }
    public String getNomeFicheiro() { return nomeFicheiro; }
    public void setNomeFicheiro(String nomeFicheiro) { this.nomeFicheiro = nomeFicheiro; }
    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }
    public byte[] getDados() { return dados; }
    public void setDados(byte[] dados) { this.dados = dados; }
    public LocalDateTime getCarregadoEm() { return carregadoEm; }
    public void setCarregadoEm(LocalDateTime carregadoEm) { this.carregadoEm = carregadoEm; }
}
