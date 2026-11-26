package src.model;
public class Assalariado extends Funcionario
{
    private int SalarioFixo;

    //CONSTRUTOR
    public Assalariado(int id, String nome, String setor, String funcao, int SalarioFixo){
        super(id, nome, setor, funcao); //Vai pegar o construtor da superclasse

        if(SalarioFixo < getSalMin())
        {
            //System.out.printf("Valor invalido, salario nao pode ser menor que 0.");
            throw new RuntimeException("O salário mínimo é"+ getSalMin()+ ", corrija");
        }
        

        this.SalarioFixo = SalarioFixo;
    }

    @Override
    public int CalcularSalario()
    {
        return SalarioFixo;
    }
    //metodo getter para o salario fixo
    public int getSalarioFixo() {
    return SalarioFixo;
}
}