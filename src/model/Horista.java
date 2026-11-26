package src.model;
public class Horista extends Funcionario
{
    private int ValorHora;
    private int HorasTrabalhadas;

    //CONSTRUTOR - PUXADO DA SUPERCLASSE

    

    public Horista (int id, String nome, String setor, String funcao, int ValorHora, int HorasTrabalhadas)
    {
        super(id, nome, setor, funcao);
        if (HorasTrabalhadas < 0 || ValorHora < 0)
        {
            throw new IllegalArgumentException("Valor por hora ou tempo de trabalho não podem ser menor que 0");
        }

        if(HorasTrabalhadas > 222)
        {
            throw new RuntimeException("Funcionário não pode trabalhar mais que 222h.");
        }

        if(ValorHora < 8)
        {
            throw new RuntimeException("Funcionário não pode receber menos que R$8/h");
        }

        this.HorasTrabalhadas = HorasTrabalhadas;
        this.ValorHora = ValorHora;
        
    }

    @Override
    public int CalcularSalario()
    {
        return ValorHora * HorasTrabalhadas;
    }
    //metodo getter para o valor por hora
    public int getValorHora() {
    return ValorHora;
}
    //metodo getter para o horas trabalhadas
    public int getHorasTrabalhadas() {
    return HorasTrabalhadas;
}
}