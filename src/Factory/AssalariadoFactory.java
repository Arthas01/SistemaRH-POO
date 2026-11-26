//in
package src.Factory;

import src.model.Funcionario;
import src.model.Assalariado;

public class AssalariadoFactory extends FuncionarioFactory {

    private int salarioFixo;

    public AssalariadoFactory(int salarioFixo) {
        this.salarioFixo = salarioFixo;
    }

    @Override
    public Funcionario criarFuncionario(
        int id,
        String nome,
        String setor,
        String funcao
    ) {

        return new Assalariado(
            id, nome, setor, funcao, salarioFixo
        );
    }
}