package src.manager;

import src.model.Funcionario;
import java.util.ArrayList;

public class Folha {

    private ArrayList<Funcionario> funcionarios;

    public Folha() {
        this.funcionarios = new ArrayList<>();
    }

    // ADICIONAR FUNCIONÁRIO
    public synchronized void addFuncionario(Funcionario f) {

        if (f == null) {
            throw new IllegalArgumentException(
                "Funcionário inválido."
            );
        }

        if (buscarPorId(f.getId()) != null) {
            throw new IllegalArgumentException(
                "Já existe um funcionário com esse ID."
            );
        }

        funcionarios.add(f);
    }

    // RETORNAR CÓPIA DA LISTA
    public synchronized ArrayList<Funcionario> getFuncionarios() {
        return new ArrayList<>(funcionarios);
    }

    // BUSCAR POR ID
    public synchronized Funcionario buscarPorId(int id) {

        for (Funcionario f : funcionarios) {

            if (f.getId() == id) {
                return f;
            }
        }

        return null;
    }

    // BUSCAR POR NOME
    public synchronized ArrayList<Funcionario> buscarPorNome(
        String nome
    ) {

        ArrayList<Funcionario> encontrados = new ArrayList<>();

        for (Funcionario f : funcionarios) {

            if (f.getNome().toLowerCase().contains(
                    nome.toLowerCase()
                )) {

                encontrados.add(f);
            }
        }

        return encontrados;
    }

    // REMOVER FUNCIONÁRIO
    public synchronized boolean removerFuncionario(int id) {

        return funcionarios.removeIf(
            f -> f.getId() == id
        );
    }

    // ATUALIZAR FUNCIONÁRIO
    public synchronized boolean atualizarFuncionario(
        int id,
        Funcionario atualizado
    ) {

        if (atualizado == null || atualizado.getId() != id) {
            throw new IllegalArgumentException(
                "O funcionário atualizado deve manter o mesmo ID."
            );
        }

        for (int i = 0; i < funcionarios.size(); i++) {

            if (funcionarios.get(i).getId() == id) {
                funcionarios.set(i, atualizado);
                return true;
            }
        }

        return false;
    }

    // CALCULAR FOLHA TOTAL
    public synchronized int CalcularFolhaTotal() {

        int total = 0;

        for (Funcionario f : funcionarios) {
            total += f.CalcularSalario();
        }

        return total;
    }

    // RELATÓRIO
    public synchronized void RelatorioFolha() {

        System.out.println("=== RELATÓRIO DA FOLHA ===");

        for (Funcionario f : funcionarios) {

            System.out.println(
                "ID: " + f.getId() +
                " | Nome: " + f.getNome() +
                " | Setor: " + f.getSetor() +
                " | Função: " + f.getFuncao() +
                " | Salário: R$ " + f.CalcularSalario()
            );
        }

        System.out.println("==========================");
        System.out.println(
            "Folha Total: R$ " + CalcularFolhaTotal()
        );
    }
}