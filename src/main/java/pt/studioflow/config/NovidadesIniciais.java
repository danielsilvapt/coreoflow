package pt.studioflow.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import pt.studioflow.model.Novidade;
import pt.studioflow.repository.NovidadeRepository;

/**
 * Na primeira vez (tabela vazia) cria rascunhos das novidades recentes e da mensagem de
 * Boas Festas, para o superadmin rever e enviar. Não envia nada.
 */
@Component
public class NovidadesIniciais implements ApplicationRunner {

    private final NovidadeRepository repo;

    public NovidadesIniciais(NovidadeRepository repo) {
        this.repo = repo;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repo.count() > 0) return;

        Novidade nov = new Novidade();
        nov.setTipo(Novidade.Tipo.NOVIDADE);
        nov.setTitulo("O que há de novo no CoreoFlow");
        nov.setTexto("""
                Nas últimas semanas lançámos várias melhorias pensadas para vos poupar tempo no dia a dia do estúdio:

                - **Faturas e recibos no Vendus**: nas mensalidades podem emitir Fatura, Recibo ou Fatura-Recibo, e consultar todos os documentos (com PDF) num ecrã próprio.
                - **Recibo automático nos pagamentos online**: quando um aluno paga online, a Fatura-Recibo pode ser emitida automaticamente no Vendus.
                - **Lembrete da mensalidade**: no fim de cada mês, os alunos recebem um lembrete automático da mensalidade seguinte.
                - **Emails mais fiáveis**: cada aluno recebe a sua própria mensagem, com o nome do estúdio; há um histórico das comunicações com o estado de entrega; e, se um email falhar, o estúdio é avisado com o motivo e o que fazer.
                - **Aulas avulsas**: histórico das aulas utilizadas e das compras de packs.
                - **Autorização de imagem**: as fichas de inscrição e de renovação incluem a autorização de captação e divulgação de imagens.
                - **Exportações para Excel**: lista de alunos com dados pessoais, e seguros com morada.
                - **Alunos em risco**: a lista mostra apenas quem frequentava o estúdio e deixou de vir.
                - **Subscrição CoreoFlow**: em Configurações → Subscrição CoreoFlow podem ver o histórico de pagamentos, descarregar os recibos e enviar o comprovativo da transferência diretamente na app.

                Como sempre, se tiverem sugestões ou dúvidas, basta responderem a este email. Muitas destas melhorias nasceram de pedidos vossos.""");
        repo.save(nov);

        Novidade festas = new Novidade();
        festas.setTipo(Novidade.Tipo.COMUNICADO);
        festas.setTitulo("Boas Festas da equipa CoreoFlow ✨");
        festas.setTexto("""
                Este ano, as vossas salas encheram-se de ensaios, de estreias, de pais orgulhosos na plateia e de alunos que chegaram tímidos e saíram a dançar. Foi um privilégio estarmos nos bastidores de tudo isso.

                Obrigado pela confiança no CoreoFlow. Cada sugestão, cada pedido e até cada "isto podia ser mais simples" ajudou-nos a melhorar a plataforma, que hoje é bem diferente (e bem melhor) do que era no início do ano. Construímo-la convosco.

                Desejamos-vos um Natal tranquilo depois da azáfama das apresentações, tempo com quem mais gostam e uma passagem de ano cheia de ritmo.

                Que **2027** traga turmas cheias, alunos felizes e muitos palcos. Nós cá estaremos, no compasso certo, para tornar a gestão mais leve e deixar mais tempo para o que realmente importa: a dança.

                **Boas Festas!**""");
        repo.save(festas);
    }
}
