// ARTHUR ALBUQUERQUE - 17078155
package src.model;


public abstract class Funcionario
{
    private int SalMin = 1621;
    private int id;
    private String nome;
    private String setor;
    private String funcao;

    //CONSTRUTOR
    public Funcionario(int id, String nome, String setor, String funcao)
    {

        if(nome == null || nome.isBlank())
        {
            throw new IllegalArgumentException("Nome inválido.");
        }

        if(setor == null || setor.isBlank())
        {
            throw new IllegalArgumentException("Setor inválido.");
        }

        if(funcao == null || funcao.isBlank())
        {
            throw new IllegalArgumentException("Função inválida.");
        }

        //this.SalMin = SalMin;
        this.id = id;
        this.nome = nome;
        this.setor = setor;
        this.funcao = funcao;
    }

    //METODO
    //Cada subclasse vai ter o seu com @override
    public abstract int CalcularSalario();


    //returns seguros
    public int getSalMin(){return this.SalMin;}
    public int getId(){return this.id;}
    public String getNome(){return this.nome;}
    public String getSetor(){return this.setor;}
    public String getFuncao(){return this.funcao;}

    //setter

    public void setNome(String nome) {

    if (nome == null || nome.isBlank()) {
        throw new IllegalArgumentException("Nome inválido.");
    }
    this.nome = nome;}

    public void setSetor(String setor) {

        if (setor == null || setor.isBlank()) {
            throw new IllegalArgumentException("Setor inválido.");
        }

        this.setor = setor;}

    public void setFuncao(String funcao) {

        if (funcao == null || funcao.isBlank()) {
            throw new IllegalArgumentException("Função inválida.");
        }

        this.funcao = funcao;}

}

