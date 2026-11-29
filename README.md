# SistemaRH-POO (com TUI Interativa + Suporte a Mouse)
## Feito com IA p/ teste do meu sistema, então não deve estar muito maneiro (Modelo usado: Hydrogen[do gemini] racicinio alto) 

Parte 2 do trabalho de POO — Sistema de Gestão de Recursos Humanos e Folha de Pagamento em Java, agora com **Interface Textual (TUI) interativa com suporte completo a mouse e teclado** (`src.TuiMain`), mantendo intacta a interface CLI original (`src.Main`).

## Como Compilar e Executar

### Linux / macOS (ou Git Bash)
```bash
cd SistemaRH
./run-tui.sh
```
Ou manualmente:
```bash
mkdir -p bin
javac -encoding UTF-8 -d bin src/*.java src/*/*.java
java -cp bin src.TuiMain
```

### Windows
Dê duplo clique em `run-tui.bat` ou execute no terminal:
```bat
run-tui.bat
```

### Executar a CLI original (modo texto clássico)
```bash
java -cp bin src.Main
```

## Recursos da TUI (`src/tui/`)
- **Suporte nativo a Mouse (Protocolo SGR + X10)**:
  - Clique nas abas superiores (`1 · Funcionários`, `2 · Relatório da Folha`, `0 · Sair`).
  - Clique em qualquer linha da tabela para selecionar o funcionário e inspecionar detalhes; **duplo clique** abre o formulário de edição.
  - **Roda do mouse (scroll)** navega pela tabela de funcionários e pelo demonstrativo da folha.
  - Clique nos filtros (`Buscar`, `Todos`, `Assalariados`, `Horistas`), botões de ação (`+ Novo`, `Editar`, `Excluir`, `Salvar CSV`), campos do formulário e seletores de contrato (`Assalariado` / `Horista`).
- **Atalhos de Teclado**:
  - `1` / `2`: Alternar abas · `↑` / `↓` ou `j` / `k`: Navegar na lista · `Enter`: Editar selecionado
  - `N`: Novo funcionário · `E`: Editar · `D`: Excluir · `/`: Buscar · `S` / `Ctrl+S`: Salvar CSV · `Q` / `0` / `Ctrl+C`: Sair
