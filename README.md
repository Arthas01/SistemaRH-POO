# SistemaRH-POO

Parte 2 do projeto de POO

# refs interessantes:
https://refactoring.guru/design-patterns/factory-method

## Estrutura do Projeto

```text
SistemaRH-POO/
├── data/
│   └── funcionarios.csv           # Base de dados persistida em CSV
└── src/
    ├── Main.java                  # Ponto de entrada da aplicação
    ├── model/                     # Entidades de domínio
    │   ├── Funcionario.java
    │   ├── Assalariado.java
    │   └── Horista.java
    ├── factory/                   # Implementação do padrão Factory Method
    │   ├── FuncionarioFactory.java
    │   ├── AssalariadoFactory.java
    │   └── HoristaFactory.java
    ├── manager/                   # Regras de negócio e controle da folha
    │   └── Folha.java
    ├── persistence/               # Leitura e escrita em arquivo
    │   └── FuncionarioRepository.java
    └── service/                   # Serviços auxiliares em execução
        └── AutoSaveService.java
