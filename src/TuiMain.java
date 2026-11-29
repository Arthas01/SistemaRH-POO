package src;

import src.manager.Folha;
import src.model.Funcionario;
import src.persistent.FuncionarioRepository;
import src.tui.SistemaRhTui;

import java.io.IOException;
import java.util.List;

public class TuiMain {

    public static void main(String[] args) {
        Folha folha = new Folha();
        FuncionarioRepository repository = new FuncionarioRepository();
        int proximoId = 1;

        try {
            List<Funcionario> carregados = repository.carregarTodos();
            for (Funcionario f : carregados) {
                folha.addFuncionario(f);
                if (f.getId() >= proximoId) {
                    proximoId = f.getId() + 1;
                }
            }

            SistemaRhTui tui = new SistemaRhTui(folha, repository, proximoId);
            tui.run();

        } catch (IOException e) {
            System.err.println("Erro ao carregar dados do SistemaRH: " + e.getMessage());
            System.err.println("Certifique-se de executar o programa a partir da pasta raiz 'SistemaRH/'.");
        }
    }
}
