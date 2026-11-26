package src.Factory;

import src.model.Funcionario;
import src.model.Horista;

public class HoristaFactory extends FuncionarioFactory {

    private int valorHora;
    private int horasTrabalhadas;

    public HoristaFactory(int valorHora, int horasTrabalhadas) {
        this.valorHora = valorHora;
        this.horasTrabalhadas = horasTrabalhadas;
    }

    @Override
    public Funcionario criarFuncionario(
        int id,
        String nome,
        String setor,
        String funcao
    ) {

        return new Horista(
            id, nome, setor, funcao,
            valorHora, horasTrabalhadas
        );
    }
}