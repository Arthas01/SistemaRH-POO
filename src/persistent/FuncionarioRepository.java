//salva e carrega os funcionario
package src.persistent;

import src.model.Funcionario;
import src.model.Assalariado;
import src.model.Horista;

import src.Factory.FuncionarioFactory;
import src.Factory.AssalariadoFactory;
import src.Factory.HoristaFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;

public class FuncionarioRepository {

    private final Path caminhoArquivo =
        Path.of("data", "funcionarios.csv");


    // SALVAR FUNCIONÁRIOS NO CSV
    public synchronized void salvarTodos(List<Funcionario> funcionarios)
            throws IOException {

        // Cria a pasta data caso ela não exista
        Files.createDirectories(caminhoArquivo.getParent());

        // Abre o arquivo para escrita
        try (BufferedWriter writer = Files.newBufferedWriter(
                caminhoArquivo, StandardCharsets.UTF_8)) {

            // Cabeçalho
            writer.write(
                "id;tipo;nome;setor;funcao;salarioFixo;valorHora;horasTrabalhadas"
            );

            writer.newLine();

            // Percorre todos os funcionários
            for (Funcionario f : funcionarios) {

                String linha;

                if (f instanceof Assalariado) {

                    Assalariado a = (Assalariado) f;

                    linha = f.getId() + ";ASSALARIADO;"
                        + f.getNome() + ";"
                        + f.getSetor() + ";"
                        + f.getFuncao() + ";"
                        + a.getSalarioFixo() + ";;";

                } else if (f instanceof Horista) {

                    Horista h = (Horista) f;

                    linha = f.getId() + ";HORISTA;"
                        + f.getNome() + ";"
                        + f.getSetor() + ";"
                        + f.getFuncao() + ";;"
                        + h.getValorHora() + ";"
                        + h.getHorasTrabalhadas();

                } else {
                    throw new IOException(
                        "Tipo de funcionário não reconhecido."
                    );
                }

                writer.write(linha);
                writer.newLine();
            }
        }
    }


    // CARREGAR FUNCIONÁRIOS DO CSV
    public ArrayList<Funcionario> carregarTodos()
            throws IOException {

        ArrayList<Funcionario> funcionarios = new ArrayList<>();

        // Se o arquivo não existir, retorna uma lista vazia
        if (!Files.exists(caminhoArquivo)) {
            return funcionarios;
        }

        try (BufferedReader reader = Files.newBufferedReader(
                caminhoArquivo, StandardCharsets.UTF_8)) {

            // Ignora o cabeçalho
            String cabecalho = reader.readLine();

            if (cabecalho == null) {
                return funcionarios;
            }

            String linha;
            int numeroLinha = 1;

            while ((linha = reader.readLine()) != null) {

                numeroLinha++;

                if (linha.isBlank()) {
                    continue;
                }

                String[] dados = linha.split(";", -1);

                if (dados.length != 8) {
                    throw new IOException(
                        "Quantidade de campos inválida na linha "
                        + numeroLinha
                    );
                }

                try {

                    int id = Integer.parseInt(dados[0]);

                    String tipo = dados[1];
                    String nome = dados[2];
                    String setor = dados[3];
                    String funcao = dados[4];

                    FuncionarioFactory fabrica;

                    if (tipo.equals("ASSALARIADO")) {

                        int salarioFixo =
                            Integer.parseInt(dados[5]);

                        fabrica =
                            new AssalariadoFactory(salarioFixo);

                    } else if (tipo.equals("HORISTA")) {

                        int valorHora =
                            Integer.parseInt(dados[6]);

                        int horasTrabalhadas =
                            Integer.parseInt(dados[7]);

                        fabrica =
                            new HoristaFactory(
                                valorHora, horasTrabalhadas
                            );

                    } else {

                        throw new IOException(
                            "Tipo desconhecido: " + tipo
                        );
                    }

                    // Recria o funcionário utilizando a fábrica
                    Funcionario funcionario =
                        fabrica.criarFuncionario(
                            id, nome, setor, funcao
                        );

                    funcionarios.add(funcionario);

                } catch (RuntimeException e) {

                    throw new IOException(
                        "Dados inválidos na linha " + numeroLinha
                        + ": " + e.getMessage(), e
                    );
                }
            }
        }

        return funcionarios;
    }
}