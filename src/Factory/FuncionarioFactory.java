package src.Factory;

import src.model.Funcionario;

public abstract class FuncionarioFactory {
        public abstract Funcionario criarFuncionario(
        int id,
        String nome,
        String setor,
        String funcao
    );
}
