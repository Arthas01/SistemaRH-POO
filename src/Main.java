package src;

import src.model.Funcionario;
import src.model.Assalariado;

import src.Factory.FuncionarioFactory;
import src.Factory.AssalariadoFactory;
import src.Factory.HoristaFactory;
import src.service.Autosave;

import src.manager.Folha;
import src.persistent.FuncionarioRepository;

import java.io.IOException;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) {

        Scanner scanner = new Scanner(System.in);

        Folha folha = new Folha();

        FuncionarioRepository repository =
            new FuncionarioRepository();

        int proximoId = 1;

        try {

            // CARREGAR FUNCIONÁRIOS EXISTENTES
            List<Funcionario> carregados =
                repository.carregarTodos();

            for (Funcionario f : carregados) {
                folha.addFuncionario(f);

                if (f.getId() >= proximoId) {
                    proximoId = f.getId() + 1;
                }
            }

            // INICIANDO O AUTOSAVE
            Autosave autoSave = new Autosave(folha, repository);
            autoSave.iniciar();

            System.out.println("=== SISTEMA RH ===");
            System.out.println(
                carregados.size() + " funcionário(s) carregado(s)."
            );

            boolean executando = true;

            while (executando) {

                System.out.println("\n===== MENU PRINCIPAL =====");
                System.out.println("1 - Funcionários");
                System.out.println("2 - Relatório da folha");
                System.out.println("0 - Sair");
                System.out.print("Escolha: ");

                int opcao = lerInteiro(scanner);

                switch (opcao) {

                    case 1:

                        proximoId = menuFuncionarios(
                            scanner, folha, repository, proximoId
                        );

                        break;

                    case 2:

                        folha.RelatorioFolha();

                        break;

                    case 0:

                        autoSave.encerrar();

                        System.out.println("Encerrando sistema...");

                        executando = false;

                        break;

                    default:

                        System.out.println("Opção inválida!");
                }
            }

        } catch (IOException e) {

            System.out.println(
                "Erro ao acessar os dados: " + e.getMessage()
            );

        } finally {

            scanner.close();
        }
    }


    // MENU E LISTA DE FUNCIONÁRIOS
    private static int menuFuncionarios(
        Scanner scanner,
        Folha folha,
        FuncionarioRepository repository,
        int proximoId
    ) throws IOException {

        boolean noMenu = true;

        while (noMenu) {

            listarFuncionarios(folha);

            System.out.println("\n1 - Adicionar funcionário");
            System.out.println("2 - Editar funcionário");
            System.out.println("3 - Excluir funcionário");
            System.out.println("0 - Voltar");
            System.out.print("Escolha: ");

            int opcao = lerInteiro(scanner);

            switch (opcao) {

                case 1:
                    proximoId = cadastrarFuncionario(
                        scanner, folha, repository, proximoId
                    );
                    break;

                case 2:
                    editarFuncionario(scanner, folha, repository);
                    break;

                case 3:
                    excluirFuncionario(scanner, folha, repository);
                    break;

                case 0:
                    noMenu = false;
                    break;

                default:
                    System.out.println("Opção inválida!");
            }
        }

        return proximoId;
    }


    private static void listarFuncionarios(Folha folha) {

        System.out.println("\n=== LISTA DE FUNCIONÁRIOS ===");

        List<Funcionario> funcionarios = folha.getFuncionarios();

        if (funcionarios.isEmpty()) {
            System.out.println("Nenhum funcionário cadastrado.");
            return;
        }

        for (Funcionario funcionario : funcionarios) {

            String tipo = funcionario instanceof Assalariado
                ? "Assalariado"
                : "Horista";

            System.out.println(
                "ID: " + funcionario.getId() +
                " | " + funcionario.getNome() +
                " | " + tipo +
                " | " + funcionario.getFuncao() +
                " | Salário: R$ " + funcionario.CalcularSalario()
            );
        }
    }


    // CADASTRO DE FUNCIONÁRIOS
    private static int cadastrarFuncionario(
        Scanner scanner,
        Folha folha,
        FuncionarioRepository repository,
        int id
    ) throws IOException {

        System.out.println("\n=== CADASTRO DE FUNCIONÁRIO ===");

        try {
            Funcionario novoFuncionario =
                lerDadosFuncionario(scanner, id);

            if (novoFuncionario == null) {
                return id;
            }

            folha.addFuncionario(novoFuncionario);
            repository.salvarTodos(folha.getFuncionarios());

            System.out.println("\nFuncionário cadastrado!");
            System.out.println("ID: " + id);

            return id + 1;

        } catch (RuntimeException e) {
            System.out.println("Erro no cadastro: " + e.getMessage());
            return id;
        }
    }


    // EDIÇÃO DE FUNCIONÁRIOS
    private static void editarFuncionario(
        Scanner scanner,
        Folha folha,
        FuncionarioRepository repository
    ) throws IOException {

        System.out.print("ID do funcionário que deseja editar: ");
        int id = lerInteiro(scanner);
        Funcionario existente = folha.buscarPorId(id);

        if (existente == null) {
            System.out.println("Funcionário não encontrado.");
            return;
        }

        System.out.println(
            "Digite os novos dados do funcionário (ID " + id + ")."
        );

        try {
            Funcionario atualizado =
                lerDadosFuncionario(scanner, id);

            if (atualizado == null) {
                return;
            }

            folha.atualizarFuncionario(id, atualizado);
            repository.salvarTodos(folha.getFuncionarios());
            System.out.println("Funcionário atualizado!");

        } catch (RuntimeException e) {
            System.out.println("Erro na edição: " + e.getMessage());
        }
    }


    // EXCLUSÃO DE FUNCIONÁRIOS
    private static void excluirFuncionario(
        Scanner scanner,
        Folha folha,
        FuncionarioRepository repository
    ) throws IOException {

        System.out.print("ID do funcionário que deseja excluir: ");
        int id = lerInteiro(scanner);
        Funcionario funcionario = folha.buscarPorId(id);

        if (funcionario == null) {
            System.out.println("Funcionário não encontrado.");
            return;
        }

        System.out.print(
            "Confirma a exclusão de " + funcionario.getNome() +
            "? (s/n): "
        );

        String confirmacao = scanner.nextLine();

        if (!confirmacao.equalsIgnoreCase("s")) {
            System.out.println("Exclusão cancelada.");
            return;
        }

        folha.removerFuncionario(id);
        repository.salvarTodos(folha.getFuncionarios());
        System.out.println("Funcionário excluído.");
    }


    // CRIA OU RECRIA FUNCIONÁRIO PELO FACTORY METHOD
    private static Funcionario lerDadosFuncionario(
        Scanner scanner,
        int id
    ) {

        System.out.println("1 - Assalariado");
        System.out.println("2 - Horista");
        System.out.print("Tipo: ");

        int tipo = lerInteiro(scanner);

        if (tipo != 1 && tipo != 2) {
            System.out.println("Tipo inválido!");
            return null;
        }

        System.out.print("Nome: ");
        String nome = scanner.nextLine();

        System.out.print("Setor: ");
        String setor = scanner.nextLine();

        System.out.print("Função: ");
        String funcao = scanner.nextLine();

        FuncionarioFactory fabrica;

        if (tipo == 1) {
            System.out.print("Salário fixo: R$ ");
            int salario = lerInteiro(scanner);
            fabrica = new AssalariadoFactory(salario);

        } else {
            System.out.print("Valor por hora: R$ ");
            int valorHora = lerInteiro(scanner);

            System.out.print("Horas trabalhadas: ");
            int horas = lerInteiro(scanner);

            fabrica = new HoristaFactory(valorHora, horas);
        }

        return fabrica.criarFuncionario(id, nome, setor, funcao);
    }


    // LEITURA DE INTEIROS
    private static int lerInteiro(Scanner scanner) {

        while (true) {

            try {

                return Integer.parseInt(scanner.nextLine());

            } catch (NumberFormatException e) {

                System.out.print(
                    "Valor inválido. Digite um número: "
                );
            }
        }
    }
}