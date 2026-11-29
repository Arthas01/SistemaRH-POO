package src.tui;

import src.Factory.AssalariadoFactory;
import src.Factory.FuncionarioFactory;
import src.Factory.HoristaFactory;
import src.manager.Folha;
import src.model.Assalariado;
import src.model.Funcionario;
import src.model.Horista;
import src.persistent.FuncionarioRepository;
import src.service.Autosave;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class SistemaRhTui {

    private enum Screen {
        FUNCIONARIOS,
        RELATORIO
    }

    private enum Modal {
        NONE,
        FORM_FUNCIONARIO,
        CONFIRM_DELETE
    }

    private enum TypeFilter {
        TODOS,
        ASSALARIADO,
        HORISTA
    }

    // ANSI Styles
    private static final String S_HEADER       = "\033[1;37;44m";
    private static final String S_HEADER_ACC   = "\033[1;33;44m";
    private static final String S_TAB_ACTIVE   = "\033[1;30;46m";
    private static final String S_TAB_INACTIVE = "\033[37;100m";
    private static final String S_BORDER       = "\033[90m";
    private static final String S_TITLE        = "\033[1;36m";
    private static final String S_TEXT         = "\033[37m";
    private static final String S_BOLD         = "\033[1;37m";
    private static final String S_MUTED        = "\033[90m";
    private static final String S_GREEN        = "\033[1;32m";
    private static final String S_YELLOW       = "\033[1;33m";
    private static final String S_CYAN         = "\033[1;36m";
    private static final String S_RED          = "\033[1;31m";
    private static final String S_ROW_SEL      = "\033[1;37;44m";
    private static final String S_BTN_PRIMARY  = "\033[1;30;42m";
    private static final String S_BTN_ACTION   = "\033[1;30;46m";
    private static final String S_BTN_DANGER   = "\033[1;37;41m";
    private static final String S_BTN_NEUTRAL  = "\033[37;100m";
    private static final String S_PILL_ACTIVE  = "\033[1;30;43m";
    private static final String S_INPUT        = "\033[37;100m";
    private static final String S_INPUT_FOCUS  = "\033[1;37;44m";
    private static final String S_MODAL_BG     = "\033[37;40m";
    private static final String S_MODAL_BORDER = "\033[1;36;40m";
    private static final String S_STATUS_BAR   = "\033[37;100m";
    private static final String S_STATUS_OK    = "\033[1;32;100m";
    private static final String S_STATUS_ERR   = "\033[1;31;100m";

    private final Folha folha;
    private final FuncionarioRepository repository;
    private final Autosave autoSave;
    private final TerminalBackend backend;
    private final InputParser parser;
    private final NumberFormat brNumber;
    private final Object renderLock = new Object();

    private int proximoId;
    private boolean running = true;

    private Screen activeScreen = Screen.FUNCIONARIOS;
    private Modal activeModal = Modal.NONE;

    // Funcionários view state
    private final StringBuilder searchQuery = new StringBuilder();
    private boolean searchFocused = false;
    private TypeFilter typeFilter = TypeFilter.TODOS;
    private int selectedIndex = 0;
    private int tableScrollOffset = 0;
    private int lastVisibleTableRows = 10;

    // Relatório view state
    private int reportScrollOffset = 0;
    private int lastVisibleReportRows = 8;

    // Form modal state
    private boolean formIsEdit = false;
    private int formEditId = -1;
    private boolean formIsHorista = false;
    private int formFocusedField = 0; // 0:nome, 1:setor, 2:funcao, 3:salario/valorHora, 4:horas
    private final StringBuilder[] formFields = new StringBuilder[] {
        new StringBuilder(),
        new StringBuilder(),
        new StringBuilder(),
        new StringBuilder(),
        new StringBuilder()
    };
    private String modalError = "";

    // Delete modal state
    private int deleteTargetId = -1;
    private String deleteTargetName = "";
    private String deleteTargetRole = "";
    private int deleteTargetSalary = 0;

    // Status bar
    private volatile String statusMessage = "Pronto. Use o mouse para clicar ou o teclado para navegar.";
    private volatile boolean statusIsError = false;
    private volatile String autosaveBadge = "Auto-save: 30s";

    private ScreenBuffer currentBuffer;

    public SistemaRhTui(
        Folha folha,
        FuncionarioRepository repository,
        int proximoId
    ) {
        this.folha = folha;
        this.repository = repository;
        this.proximoId = proximoId;
        this.backend = new TerminalBackend();
        this.parser = new InputParser(System.in);
        this.brNumber = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"));

        this.autoSave = new Autosave(folha, repository, msg -> {
            this.autosaveBadge = msg;
            if (running && currentBuffer != null) {
                renderScreen();
            }
        });
    }

    public void run() {
        backend.enterTuiMode();
        autoSave.iniciar();

        try {
            renderScreen();

            while (running) {
                InputEvent event = parser.nextEvent();
                if (event.getType() == InputEvent.Type.EOF) {
                    break;
                }
                handleEvent(event);
                if (running) {
                    renderScreen();
                }
            }
        } catch (IOException e) {
            setStatus("Erro de E/S no terminal: " + e.getMessage(), true);
        } finally {
            autoSave.encerrar();
            backend.exitTuiMode();
        }
    }

    private void setStatus(String message, boolean isError) {
        this.statusMessage = message;
        this.statusIsError = isError;
    }

    private String formatMoney(int value) {
        return "R$ " + brNumber.format(value);
    }

    private List<Funcionario> getFilteredFuncionarios() {
        List<Funcionario> all = folha.getFuncionarios();
        String query = searchQuery.toString().trim().toLowerCase(Locale.ROOT);
        List<Funcionario> result = new ArrayList<>();

        for (Funcionario f : all) {
            if (typeFilter == TypeFilter.ASSALARIADO && !(f instanceof Assalariado)) {
                continue;
            }
            if (typeFilter == TypeFilter.HORISTA && !(f instanceof Horista)) {
                continue;
            }
            if (!query.isEmpty()) {
                boolean matches =
                    String.valueOf(f.getId()).equals(query) ||
                    f.getNome().toLowerCase(Locale.ROOT).contains(query) ||
                    f.getSetor().toLowerCase(Locale.ROOT).contains(query) ||
                    f.getFuncao().toLowerCase(Locale.ROOT).contains(query);
                if (!matches) {
                    continue;
                }
            }
            result.add(f);
        }
        return result;
    }

    private Funcionario getSelectedFuncionario(List<Funcionario> filtered) {
        if (filtered.isEmpty()) {
            selectedIndex = 0;
            tableScrollOffset = 0;
            return null;
        }
        if (selectedIndex < 0) {
            selectedIndex = 0;
        }
        if (selectedIndex >= filtered.size()) {
            selectedIndex = filtered.size() - 1;
        }
        return filtered.get(selectedIndex);
    }

    private void ensureSelectionVisible(int totalRows) {
        if (totalRows <= 0) {
            selectedIndex = 0;
            tableScrollOffset = 0;
            return;
        }
        if (selectedIndex < tableScrollOffset) {
            tableScrollOffset = selectedIndex;
        }
        if (selectedIndex >= tableScrollOffset + lastVisibleTableRows) {
            tableScrollOffset = selectedIndex - lastVisibleTableRows + 1;
        }
        int maxOffset = Math.max(0, totalRows - lastVisibleTableRows);
        if (tableScrollOffset > maxOffset) {
            tableScrollOffset = maxOffset;
        }
        if (tableScrollOffset < 0) {
            tableScrollOffset = 0;
        }
    }

    // ==================== EVENT HANDLING ====================

    private void handleEvent(InputEvent event) {
        InputEvent.Type type = event.getType();

        if (type == InputEvent.Type.CTRL_C) {
            running = false;
            return;
        }

        if (type == InputEvent.Type.MOUSE_CLICK || type == InputEvent.Type.MOUSE_DOUBLE_CLICK) {
            handleMouseClick(event);
            return;
        }

        if (type == InputEvent.Type.MOUSE_WHEEL_UP) {
            handleMouseWheel(-1);
            return;
        }

        if (type == InputEvent.Type.MOUSE_WHEEL_DOWN) {
            handleMouseWheel(1);
            return;
        }

        if (activeModal == Modal.FORM_FUNCIONARIO) {
            handleFormModalKey(event);
            return;
        }

        if (activeModal == Modal.CONFIRM_DELETE) {
            handleDeleteModalKey(event);
            return;
        }

        // Global shortcuts when no modal is open
        if (type == InputEvent.Type.CTRL_S) {
            salvarAgora();
            return;
        }

        if (activeScreen == Screen.FUNCIONARIOS && searchFocused) {
            handleSearchInputKey(event);
            return;
        }

        switch (type) {
            case CHAR:
                handleMainCharShortcut(Character.toLowerCase(event.getChar()));
                break;
            case UP:
                moveSelection(-1);
                break;
            case DOWN:
                moveSelection(1);
                break;
            case PAGE_UP:
                moveSelection(-Math.max(1, lastVisibleTableRows));
                break;
            case PAGE_DOWN:
                moveSelection(Math.max(1, lastVisibleTableRows));
                break;
            case HOME:
                if (activeScreen == Screen.FUNCIONARIOS) {
                    selectedIndex = 0;
                    ensureSelectionVisible(getFilteredFuncionarios().size());
                } else {
                    reportScrollOffset = 0;
                }
                break;
            case END:
                if (activeScreen == Screen.FUNCIONARIOS) {
                    int size = getFilteredFuncionarios().size();
                    selectedIndex = Math.max(0, size - 1);
                    ensureSelectionVisible(size);
                } else {
                    reportScrollOffset = Math.max(0, folha.getFuncionarios().size() - lastVisibleReportRows);
                }
                break;
            case ENTER:
                if (activeScreen == Screen.FUNCIONARIOS) {
                    openEditModal();
                }
                break;
            case ESCAPE:
                if (!searchQuery.isEmpty()) {
                    searchQuery.setLength(0);
                    selectedIndex = 0;
                    tableScrollOffset = 0;
                    setStatus("Filtro de busca limpo.", false);
                }
                break;
            default:
                break;
        }
    }

    private void handleMainCharShortcut(char ch) {
        switch (ch) {
            case '1':
                activeScreen = Screen.FUNCIONARIOS;
                searchFocused = false;
                break;
            case '2':
                activeScreen = Screen.RELATORIO;
                searchFocused = false;
                reportScrollOffset = 0;
                break;
            case '0':
            case 'q':
                running = false;
                break;
            case '/':
                if (activeScreen == Screen.FUNCIONARIOS) {
                    searchFocused = true;
                    setStatus("Digite para filtrar por nome, setor, função ou ID (Esc para sair).", false);
                }
                break;
            case 'n':
                if (activeScreen == Screen.FUNCIONARIOS) {
                    openNewModal();
                }
                break;
            case 'e':
                if (activeScreen == Screen.FUNCIONARIOS) {
                    openEditModal();
                }
                break;
            case 'd':
                if (activeScreen == Screen.FUNCIONARIOS) {
                    openDeleteModal();
                }
                break;
            case 's':
                salvarAgora();
                break;
            case 'j':
                moveSelection(1);
                break;
            case 'k':
                moveSelection(-1);
                break;
            default:
                break;
        }
    }

    private void handleSearchInputKey(InputEvent event) {
        switch (event.getType()) {
            case ESCAPE:
            case ENTER:
            case TAB:
                searchFocused = false;
                setStatus("Busca aplicada: " + getFilteredFuncionarios().size() + " resultado(s).", false);
                break;
            case BACKSPACE:
                if (searchQuery.length() > 0) {
                    searchQuery.deleteCharAt(searchQuery.length() - 1);
                    selectedIndex = 0;
                    tableScrollOffset = 0;
                }
                break;
            case CHAR:
                char ch = event.getChar();
                if (ch != ';' && searchQuery.length() < 32) {
                    searchQuery.append(ch);
                    selectedIndex = 0;
                    tableScrollOffset = 0;
                }
                break;
            case DOWN:
                searchFocused = false;
                moveSelection(1);
                break;
            default:
                break;
        }
    }

    private void moveSelection(int delta) {
        if (activeScreen == Screen.FUNCIONARIOS) {
            List<Funcionario> filtered = getFilteredFuncionarios();
            if (filtered.isEmpty()) {
                return;
            }
            selectedIndex = Math.max(0, Math.min(filtered.size() - 1, selectedIndex + delta));
            ensureSelectionVisible(filtered.size());
        } else {
            int maxOffset = Math.max(0, folha.getFuncionarios().size() - lastVisibleReportRows);
            reportScrollOffset = Math.max(0, Math.min(maxOffset, reportScrollOffset + delta));
        }
    }

    private void handleMouseWheel(int delta) {
        if (activeModal != Modal.NONE) {
            return;
        }
        if (activeScreen == Screen.FUNCIONARIOS) {
            List<Funcionario> filtered = getFilteredFuncionarios();
            if (filtered.isEmpty()) {
                return;
            }
            int maxOffset = Math.max(0, filtered.size() - lastVisibleTableRows);
            tableScrollOffset = Math.max(0, Math.min(maxOffset, tableScrollOffset + delta));
            selectedIndex = Math.max(0, Math.min(filtered.size() - 1, selectedIndex + delta));
        } else {
            int maxOffset = Math.max(0, folha.getFuncionarios().size() - lastVisibleReportRows);
            reportScrollOffset = Math.max(0, Math.min(maxOffset, reportScrollOffset + delta));
        }
    }

    private void handleMouseClick(InputEvent event) {
        if (currentBuffer == null) {
            return;
        }
        int x = event.getX();
        int y = event.getY();
        boolean isDouble = event.getType() == InputEvent.Type.MOUSE_DOUBLE_CLICK;

        HitRegion region = currentBuffer.hitTest(x, y);
        if (region == null) {
            if (activeModal == Modal.NONE && searchFocused) {
                searchFocused = false;
            }
            return;
        }

        String action = region.getAction();
        int payload = region.getPayload();

        // Modal actions take priority
        if (activeModal == Modal.FORM_FUNCIONARIO) {
            switch (action) {
                case "MODAL_TYPE_ASSAL":
                    formIsHorista = false;
                    if (formFocusedField > 3) {
                        formFocusedField = 3;
                    }
                    modalError = "";
                    break;
                case "MODAL_TYPE_HOR":
                    formIsHorista = true;
                    modalError = "";
                    break;
                case "MODAL_FIELD":
                    formFocusedField = payload;
                    break;
                case "MODAL_SUBMIT":
                    submitFormModal();
                    break;
                case "MODAL_CANCEL":
                    activeModal = Modal.NONE;
                    setStatus("Operação cancelada.", false);
                    break;
                default:
                    break;
            }
            return;
        }

        if (activeModal == Modal.CONFIRM_DELETE) {
            switch (action) {
                case "DEL_CONFIRM":
                    confirmDelete();
                    break;
                case "MODAL_CANCEL":
                    activeModal = Modal.NONE;
                    setStatus("Exclusão cancelada.", false);
                    break;
                default:
                    break;
            }
            return;
        }

        // Main screen actions
        searchFocused = "SEARCH_FOCUS".equals(action);

        switch (action) {
            case "TAB_FUNC":
                activeScreen = Screen.FUNCIONARIOS;
                break;
            case "TAB_REL":
                activeScreen = Screen.RELATORIO;
                reportScrollOffset = 0;
                break;
            case "TAB_SAIR":
                running = false;
                break;
            case "SEARCH_FOCUS":
                setStatus("Digite para filtrar funcionários (clique fora ou pressione Enter para concluir).", false);
                break;
            case "SEARCH_CLEAR":
                searchQuery.setLength(0);
                selectedIndex = 0;
                tableScrollOffset = 0;
                setStatus("Busca limpa.", false);
                break;
            case "FILTER_ALL":
                typeFilter = TypeFilter.TODOS;
                selectedIndex = 0;
                tableScrollOffset = 0;
                break;
            case "FILTER_ASSAL":
                typeFilter = TypeFilter.ASSALARIADO;
                selectedIndex = 0;
                tableScrollOffset = 0;
                break;
            case "FILTER_HOR":
                typeFilter = TypeFilter.HORISTA;
                selectedIndex = 0;
                tableScrollOffset = 0;
                break;
            case "ROW_SELECT":
                selectedIndex = payload;
                if (isDouble) {
                    openEditModal();
                }
                break;
            case "SCROLL_UP":
                handleMouseWheel(-1);
                break;
            case "SCROLL_DOWN":
                handleMouseWheel(1);
                break;
            case "BTN_NEW":
                openNewModal();
                break;
            case "BTN_EDIT":
                openEditModal();
                break;
            case "BTN_DEL":
                openDeleteModal();
                break;
            case "BTN_SAVE":
                salvarAgora();
                break;
            default:
                break;
        }
    }

    // ==================== MODALS & CRUD ACTIONS ====================

    private void openNewModal() {
        formIsEdit = false;
        formEditId = proximoId;
        formIsHorista = false;
        formFocusedField = 0;
        modalError = "";
        for (StringBuilder sb : formFields) {
            sb.setLength(0);
        }
        activeModal = Modal.FORM_FUNCIONARIO;
    }

    private void openEditModal() {
        List<Funcionario> filtered = getFilteredFuncionarios();
        Funcionario target = getSelectedFuncionario(filtered);
        if (target == null) {
            setStatus("Nenhum funcionário selecionado para editar.", true);
            return;
        }

        formIsEdit = true;
        formEditId = target.getId();
        formFocusedField = 0;
        modalError = "";

        for (StringBuilder sb : formFields) {
            sb.setLength(0);
        }

        formFields[0].append(target.getNome());
        formFields[1].append(target.getSetor());
        formFields[2].append(target.getFuncao());

        if (target instanceof Assalariado) {
            Assalariado a = (Assalariado) target;
            formIsHorista = false;
            formFields[3].append(a.getSalarioFixo());
        } else if (target instanceof Horista) {
            Horista h = (Horista) target;
            formIsHorista = true;
            formFields[3].append(h.getValorHora());
            formFields[4].append(h.getHorasTrabalhadas());
        }

        activeModal = Modal.FORM_FUNCIONARIO;
    }

    private void handleFormModalKey(InputEvent event) {
        int maxField = formIsHorista ? 4 : 3;

        switch (event.getType()) {
            case ESCAPE:
                activeModal = Modal.NONE;
                setStatus("Cadastro/edição cancelado.", false);
                break;
            case TAB:
            case DOWN:
                formFocusedField = (formFocusedField + 1) % (maxField + 1);
                break;
            case SHIFT_TAB:
            case UP:
                formFocusedField = (formFocusedField - 1 + (maxField + 1)) % (maxField + 1);
                break;
            case LEFT:
                if (formFocusedField == 0 && formFields[0].length() == 0) {
                    formIsHorista = false;
                }
                break;
            case RIGHT:
                if (formFocusedField == 0 && formFields[0].length() == 0) {
                    formIsHorista = true;
                }
                break;
            case ENTER:
                if (formFocusedField < maxField) {
                    formFocusedField++;
                } else {
                    submitFormModal();
                }
                break;
            case BACKSPACE:
                StringBuilder cur = formFields[formFocusedField];
                if (cur.length() > 0) {
                    cur.deleteCharAt(cur.length() - 1);
                    modalError = "";
                }
                break;
            case CHAR:
                char ch = event.getChar();
                if (ch == ';') {
                    return; // Prevent CSV delimiter injection
                }
                boolean isNumericField = formFocusedField >= 3;
                if (isNumericField && !Character.isDigit(ch)) {
                    return;
                }
                int maxLen = isNumericField ? 9 : 34;
                if (formFields[formFocusedField].length() < maxLen) {
                    formFields[formFocusedField].append(ch);
                    modalError = "";
                }
                break;
            default:
                break;
        }
    }

    private void submitFormModal() {
        String nome = formFields[0].toString().trim();
        String setor = formFields[1].toString().trim();
        String funcao = formFields[2].toString().trim();
        String val1Str = formFields[3].toString().trim();
        String val2Str = formFields[4].toString().trim();

        if (nome.isEmpty() || setor.isEmpty() || funcao.isEmpty()) {
            modalError = "Preencha Nome, Setor e Função.";
            return;
        }

        if (val1Str.isEmpty() || (formIsHorista && val2Str.isEmpty())) {
            modalError = "Preencha todos os valores numéricos.";
            return;
        }

        try {
            FuncionarioFactory fabrica;
            if (!formIsHorista) {
                int salarioFixo = Integer.parseInt(val1Str);
                fabrica = new AssalariadoFactory(salarioFixo);
            } else {
                int valorHora = Integer.parseInt(val1Str);
                int horas = Integer.parseInt(val2Str);
                fabrica = new HoristaFactory(valorHora, horas);
            }

            Funcionario funcionario = fabrica.criarFuncionario(formEditId, nome, setor, funcao);

            if (formIsEdit) {
                folha.atualizarFuncionario(formEditId, funcionario);
                repository.salvarTodos(folha.getFuncionarios());
                activeModal = Modal.NONE;
                setStatus("Funcionário ID " + formEditId + " (" + nome + ") atualizado e salvo!", false);
            } else {
                folha.addFuncionario(funcionario);
                repository.salvarTodos(folha.getFuncionarios());
                proximoId++;
                activeModal = Modal.NONE;
                List<Funcionario> filtered = getFilteredFuncionarios();
                for (int i = 0; i < filtered.size(); i++) {
                    if (filtered.get(i).getId() == funcionario.getId()) {
                        selectedIndex = i;
                        break;
                    }
                }
                ensureSelectionVisible(filtered.size());
                setStatus("Funcionário ID " + funcionario.getId() + " (" + nome + ") cadastrado e salvo!", false);
            }
        } catch (NumberFormatException e) {
            modalError = "Valor numérico inválido.";
        } catch (RuntimeException e) {
            modalError = e.getMessage();
        } catch (IOException e) {
            modalError = "Erro ao salvar CSV: " + e.getMessage();
        }
    }

    private void openDeleteModal() {
        List<Funcionario> filtered = getFilteredFuncionarios();
        Funcionario target = getSelectedFuncionario(filtered);
        if (target == null) {
            setStatus("Nenhum funcionário selecionado para excluir.", true);
            return;
        }
        deleteTargetId = target.getId();
        deleteTargetName = target.getNome();
        deleteTargetRole = target.getSetor() + " · " + target.getFuncao();
        deleteTargetSalary = target.CalcularSalario();
        activeModal = Modal.CONFIRM_DELETE;
    }

    private void handleDeleteModalKey(InputEvent event) {
        switch (event.getType()) {
            case ENTER:
                confirmDelete();
                break;
            case ESCAPE:
                activeModal = Modal.NONE;
                setStatus("Exclusão cancelada.", false);
                break;
            case CHAR:
                char c = Character.toLowerCase(event.getChar());
                if (c == 's' || c == 'y') {
                    confirmDelete();
                } else if (c == 'n') {
                    activeModal = Modal.NONE;
                    setStatus("Exclusão cancelada.", false);
                }
                break;
            default:
                break;
        }
    }

    private void confirmDelete() {
        try {
            folha.removerFuncionario(deleteTargetId);
            repository.salvarTodos(folha.getFuncionarios());
            activeModal = Modal.NONE;
            List<Funcionario> filtered = getFilteredFuncionarios();
            if (selectedIndex >= filtered.size()) {
                selectedIndex = Math.max(0, filtered.size() - 1);
            }
            ensureSelectionVisible(filtered.size());
            setStatus("Funcionário ID " + deleteTargetId + " (" + deleteTargetName + ") excluído.", false);
        } catch (IOException e) {
            activeModal = Modal.NONE;
            setStatus("Erro ao salvar após exclusão: " + e.getMessage(), true);
        }
    }

    private void salvarAgora() {
        try {
            repository.salvarTodos(folha.getFuncionarios());
            setStatus("Dados salvos manualmente em data/funcionarios.csv!", false);
        } catch (IOException e) {
            setStatus("Falha ao salvar CSV: " + e.getMessage(), true);
        }
    }

    // ==================== RENDERING ====================

    private void renderScreen() {
        synchronized (renderLock) {
            int[] size = backend.getTerminalSize();
            int w = size[0];
            int h = size[1];

            ScreenBuffer buf = new ScreenBuffer(w, h);
            drawHeaderAndTabs(buf);

            if (activeScreen == Screen.FUNCIONARIOS) {
                drawFuncionariosView(buf);
            } else {
                drawRelatorioView(buf);
            }

            drawFooter(buf);

            if (activeModal == Modal.FORM_FUNCIONARIO) {
                drawFormModal(buf);
            } else if (activeModal == Modal.CONFIRM_DELETE) {
                drawDeleteModal(buf);
            }

            this.currentBuffer = buf;
            backend.writeRaw(buf.render());
        }
    }

    private void drawHeaderAndTabs(ScreenBuffer buf) {
        int w = buf.getWidth();
        List<Funcionario> todos = folha.getFuncionarios();
        int totalFolha = folha.CalcularFolhaTotal();

        // Row 1: Top title banner
        buf.fillRect(1, 1, w, 1, ' ', S_HEADER);
        buf.print(2, 1, "◆ SISTEMA RH — GESTÃO DE PESSOAL & FOLHA", S_HEADER);

        String summary = "Equipe: " + todos.size() + "  │  Folha Total: " + formatMoney(totalFolha);
        if (w - summary.length() > 44) {
            buf.print(w - summary.length() - 1, 1, summary, S_HEADER_ACC);
        }

        // Row 2: Clickable navigation tabs + autosave indicator
        buf.fillRect(1, 2, w, 2, ' ', S_BORDER);
        int x = 2;
        x = buf.drawButton(
            x, 2,
            " 1 · Funcionários ",
            activeScreen == Screen.FUNCIONARIOS ? S_TAB_ACTIVE : S_TAB_INACTIVE,
            "TAB_FUNC", 0
        ) + 1;

        x = buf.drawButton(
            x, 2,
            " 2 · Relatório da Folha ",
            activeScreen == Screen.RELATORIO ? S_TAB_ACTIVE : S_TAB_INACTIVE,
            "TAB_REL", 0
        ) + 1;

        buf.drawButton(
            x, 2,
            " 0 · Sair ",
            S_TAB_INACTIVE,
            "TAB_SAIR", 0
        );

        if (w - autosaveBadge.length() > 58) {
            buf.print(w - autosaveBadge.length() - 1, 2, autosaveBadge, S_GREEN);
        }
    }

    private void drawFuncionariosView(ScreenBuffer buf) {
        int w = buf.getWidth();
        int h = buf.getHeight();

        // Row 4: Search bar & contract type filter pills
        int sx = 2;
        String searchLabel = " Buscar (/): ";
        buf.print(sx, 4, searchLabel, S_BOLD);
        sx += searchLabel.length();

        int searchBoxWidth = Math.min(26, Math.max(14, w - 62));
        String queryText = searchQuery.toString();
        String displayQuery = queryText.isEmpty() && !searchFocused
            ? "nome, setor, cargo..."
            : queryText + (searchFocused ? "█" : "");
        String searchStyle = searchFocused ? S_INPUT_FOCUS : (queryText.isEmpty() ? S_MUTED : S_INPUT);
        String paddedSearch = " " + ScreenBuffer.padRight(displayQuery, searchBoxWidth - 2) + " ";
        sx = buf.drawButton(sx, 4, paddedSearch, searchStyle, "SEARCH_FOCUS", 0);

        if (!queryText.isEmpty()) {
            sx = buf.drawButton(sx, 4, " ✕ ", S_BTN_DANGER, "SEARCH_CLEAR", 0);
        }

        sx += 2;
        sx = buf.drawButton(
            sx, 4, " Todos ",
            typeFilter == TypeFilter.TODOS ? S_PILL_ACTIVE : S_BTN_NEUTRAL,
            "FILTER_ALL", 0
        ) + 1;
        sx = buf.drawButton(
            sx, 4, " Assalariados ",
            typeFilter == TypeFilter.ASSALARIADO ? S_PILL_ACTIVE : S_BTN_NEUTRAL,
            "FILTER_ASSAL", 0
        ) + 1;
        buf.drawButton(
            sx, 4, " Horistas ",
            typeFilter == TypeFilter.HORISTA ? S_PILL_ACTIVE : S_BTN_NEUTRAL,
            "FILTER_HOR", 0
        );

        // Layout: Top table box + Bottom Selected Employee Inspector + Action toolbar
        int actionRowY = h - 2;
        int detailBoxH = 5;
        int detailBoxY1 = actionRowY - detailBoxH;
        int detailBoxY2 = actionRowY - 1;
        int tableBoxY1 = 5;
        int tableBoxY2 = detailBoxY1 - 1;

        List<Funcionario> filtered = getFilteredFuncionarios();
        Funcionario selected = getSelectedFuncionario(filtered);

        String tableTitle = "Funcionários (" + filtered.size() + " exibido(s)) — Clique para selecionar, duplo clique para editar";
        buf.drawBox(2, tableBoxY1, w - 1, tableBoxY2, tableTitle, S_BORDER, S_TITLE);

        // Table column header at tableBoxY1 + 1
        int headerY = tableBoxY1 + 1;
        int innerW = w - 5; // inside left/right borders + scrollbar column
        renderTableHeader(buf, 3, headerY, innerW);

        // Separator line at tableBoxY1 + 2
        for (int cx = 3; cx <= w - 2; cx++) {
            buf.put(cx, tableBoxY1 + 2, '─', S_BORDER);
        }

        int dataStartY = tableBoxY1 + 3;
        int dataEndY = tableBoxY2 - 1;
        lastVisibleTableRows = Math.max(1, dataEndY - dataStartY + 1);
        ensureSelectionVisible(filtered.size());

        // Scrollbar buttons on right inner column (w - 2)
        buf.drawButton(w - 2, dataStartY, "▲", S_CYAN, "SCROLL_UP", 0);
        if (dataEndY > dataStartY) {
            buf.drawButton(w - 2, dataEndY, "▼", S_CYAN, "SCROLL_DOWN", 0);
        }
        for (int sy = dataStartY + 1; sy < dataEndY; sy++) {
            buf.put(w - 2, sy, '│', S_BORDER);
        }

        if (filtered.isEmpty()) {
            buf.printCenter(4, w - 4, dataStartY + (lastVisibleTableRows / 2),
                "Nenhum funcionário encontrado com os filtros atuais.", S_MUTED);
        } else {
            for (int i = 0; i < lastVisibleTableRows; i++) {
                int idx = tableScrollOffset + i;
                if (idx >= filtered.size()) {
                    break;
                }
                int rowY = dataStartY + i;
                Funcionario f = filtered.get(idx);
                boolean isSelected = (idx == selectedIndex);

                renderEmployeeRow(buf, 3, rowY, innerW, f, isSelected);
                buf.addHitRegion(3, rowY, w - 3, rowY, "ROW_SELECT", idx);
            }
        }

        // Selected Employee Inspector Card
        drawDetailInspector(buf, 2, detailBoxY1, w - 1, detailBoxY2, selected);

        // Action Toolbar at actionRowY
        int bx = 2;
        bx = buf.drawButton(bx, actionRowY, " + Novo (N) ", S_BTN_PRIMARY, "BTN_NEW", 0) + 1;
        bx = buf.drawButton(bx, actionRowY, " ✎ Editar (E) ", S_BTN_ACTION, "BTN_EDIT", 0) + 1;
        bx = buf.drawButton(bx, actionRowY, " ✕ Excluir (D) ", S_BTN_DANGER, "BTN_DEL", 0) + 1;
        buf.drawButton(bx, actionRowY, " ✓ Salvar CSV (S) ", S_BTN_NEUTRAL, "BTN_SAVE", 0);
    }

    private void renderTableHeader(ScreenBuffer buf, int x, int y, int innerW) {
        int idW = 5;
        int tipoW = 12;
        int salW = 13;
        int baseW = innerW >= 96 ? 20 : 0;
        int rem = Math.max(24, innerW - idW - tipoW - salW - baseW - 4);
        int nomeW = (int) (rem * 0.40);
        int setorW = (int) (rem * 0.28);
        int funcW = rem - nomeW - setorW;

        StringBuilder sb = new StringBuilder();
        sb.append("  ");
        sb.append(ScreenBuffer.padRight("ID", idW));
        sb.append(ScreenBuffer.padRight("Nome", nomeW));
        sb.append(ScreenBuffer.padRight("Tipo", tipoW));
        sb.append(ScreenBuffer.padRight("Setor", setorW));
        sb.append(ScreenBuffer.padRight("Função", funcW));
        if (baseW > 0) {
            sb.append(ScreenBuffer.padRight("Base / Regime", baseW));
        }
        sb.append(ScreenBuffer.padLeft("Salário", salW));

        buf.printClipped(x, y, innerW, sb.toString(), S_BOLD);
    }

    private void renderEmployeeRow(ScreenBuffer buf, int x, int y, int innerW, Funcionario f, boolean selected) {
        int idW = 5;
        int tipoW = 12;
        int salW = 13;
        int baseW = innerW >= 96 ? 20 : 0;
        int rem = Math.max(24, innerW - idW - tipoW - salW - baseW - 4);
        int nomeW = (int) (rem * 0.40);
        int setorW = (int) (rem * 0.28);
        int funcW = rem - nomeW - setorW;

        boolean isAssal = f instanceof Assalariado;
        String tipoStr = isAssal ? "Assalariado" : "Horista";
        String baseStr;
        if (isAssal) {
            baseStr = "Fixo mensal";
        } else {
            Horista h = (Horista) f;
            baseStr = "R$" + h.getValorHora() + "/h × " + h.getHorasTrabalhadas() + "h";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(selected ? "▸ " : "  ");
        sb.append(ScreenBuffer.padRight(String.format("#%02d", f.getId()), idW));
        sb.append(ScreenBuffer.padRight(f.getNome(), nomeW));
        sb.append(ScreenBuffer.padRight(tipoStr, tipoW));
        sb.append(ScreenBuffer.padRight(f.getSetor(), setorW));
        sb.append(ScreenBuffer.padRight(f.getFuncao(), funcW));
        if (baseW > 0) {
            sb.append(ScreenBuffer.padRight(baseStr, baseW));
        }
        sb.append(ScreenBuffer.padLeft(formatMoney(f.CalcularSalario()), salW));

        String rowStyle = selected ? S_ROW_SEL : (isAssal ? S_TEXT : S_CYAN);
        buf.printClipped(x, y, innerW, sb.toString(), rowStyle);
    }

    private void drawDetailInspector(ScreenBuffer buf, int x1, int y1, int x2, int y2, Funcionario f) {
        buf.drawBox(x1, y1, x2, y2, "Detalhes do Funcionário Selecionado", S_BORDER, S_TITLE);
        int innerW = x2 - x1 - 3;

        if (f == null) {
            buf.printClipped(x1 + 2, y1 + 2, innerW,
                "Nenhum funcionário selecionado. Clique em '+ Novo (N)' para cadastrar.", S_MUTED);
            return;
        }

        int totalFolha = Math.max(1, folha.CalcularFolhaTotal());
        int salario = f.CalcularSalario();
        double pct = (salario * 100.0) / totalFolha;

        String line1 = String.format(
            "ID #%02d  │  Nome: %s  │  Setor: %s  │  Função: %s",
            f.getId(), f.getNome(), f.getSetor(), f.getFuncao()
        );
        buf.printClipped(x1 + 2, y1 + 1, innerW, line1, S_BOLD);

        String calculo;
        if (f instanceof Assalariado) {
            Assalariado a = (Assalariado) f;
            calculo = "Contrato: Assalariado (Salário Fixo: " + formatMoney(a.getSalarioFixo()) +
                " · Mínimo legal: " + formatMoney(f.getSalMin()) + ")";
        } else {
            Horista h = (Horista) f;
            calculo = "Contrato: Horista (" + formatMoney(h.getValorHora()) + "/h × " +
                h.getHorasTrabalhadas() + "h trabalhadas = " + formatMoney(salario) + ")";
        }
        buf.printClipped(x1 + 2, y1 + 2, innerW, calculo, S_CYAN);

        String line3 = String.format(
            Locale.ROOT,
            "Remuneração Final: %s  │  Impacto na Folha Total: %.1f%%",
            formatMoney(salario), pct
        );
        buf.printClipped(x1 + 2, y1 + 3, innerW, line3, S_GREEN);
    }

    private void drawRelatorioView(ScreenBuffer buf) {
        int w = buf.getWidth();
        int h = buf.getHeight();
        List<Funcionario> todos = folha.getFuncionarios();

        int totalFolha = folha.CalcularFolhaTotal();
        int count = todos.size();
        int media = count > 0 ? totalFolha / count : 0;

        int assalCount = 0;
        int assalTotal = 0;
        int horCount = 0;
        int horTotal = 0;
        int maiorSal = 0;
        String maiorNome = "-";

        Map<String, int[]> porSetor = new LinkedHashMap<>(); // [count, sumSalario]

        for (Funcionario f : todos) {
            int sal = f.CalcularSalario();
            if (sal > maiorSal) {
                maiorSal = sal;
                maiorNome = f.getNome();
            }
            if (f instanceof Assalariado) {
                assalCount++;
                assalTotal += sal;
            } else {
                horCount++;
                horTotal += sal;
            }
            int[] agg = porSetor.computeIfAbsent(f.getSetor(), k -> new int[2]);
            agg[0]++;
            agg[1] += sal;
        }

        // KPI Box (Rows 4..8)
        buf.drawBox(2, 4, w - 1, 8, "Resumo Executivo da Folha Salarial", S_BORDER, S_TITLE);
        int innerW = w - 5;

        String kpi1 = "Folha Mensal Total: " + formatMoney(totalFolha) +
            "   │   Total de Colaboradores: " + count +
            "   │   Média Salarial: " + formatMoney(media);
        buf.printClipped(4, 5, innerW, kpi1, S_BOLD);

        String kpi2 = "Assalariados: " + assalCount + " (" + formatMoney(assalTotal) + ")" +
            "   │   Horistas: " + horCount + " (" + formatMoney(horTotal) + ")" +
            "   │   Maior Salário: " + formatMoney(maiorSal) + " (" + maiorNome + ")";
        buf.printClipped(4, 6, innerW, kpi2, S_CYAN);

        // Visual split bar Assalariados vs Horistas
        int barW = Math.min(48, Math.max(16, w - 44));
        int assalChars = totalFolha > 0 ? (int) Math.round((assalTotal * (double) barW) / totalFolha) : 0;
        assalChars = Math.max(0, Math.min(barW, assalChars));
        int horChars = barW - assalChars;
        double assalPct = totalFolha > 0 ? (assalTotal * 100.0) / totalFolha : 0.0;
        double horPct = totalFolha > 0 ? (horTotal * 100.0) / totalFolha : 0.0;

        buf.print(4, 7, "Composição: ", S_TEXT);
        buf.print(16, 7, "█".repeat(assalChars), S_GREEN);
        buf.print(16 + assalChars, 7, "░".repeat(horChars), S_YELLOW);
        String leg = String.format(Locale.ROOT, "  Assalariados %.1f%% │ Horistas %.1f%%", assalPct, horPct);
        buf.printClipped(16 + barW, 7, Math.max(1, w - 18 - barW), leg, S_TEXT);

        // Middle: Sector distribution + Right/Bottom: Itemized Payroll
        List<Map.Entry<String, int[]>> setores = new ArrayList<>(porSetor.entrySet());
        setores.sort(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[1]).reversed());

        int sectorBoxH = Math.min(Math.max(5, setores.size() + 2), 9);
        int sectorY1 = 9;
        int sectorY2 = sectorY1 + sectorBoxH - 1;

        buf.drawBox(2, sectorY1, w - 1, sectorY2, "Distribuição de Custos por Setor", S_BORDER, S_TITLE);
        int maxSectorRows = sectorBoxH - 2;
        for (int i = 0; i < Math.min(setores.size(), maxSectorRows); i++) {
            Map.Entry<String, int[]> entry = setores.get(i);
            String setor = entry.getKey();
            int qtd = entry.getValue()[0];
            int soma = entry.getValue()[1];
            double pctSetor = totalFolha > 0 ? (soma * 100.0) / totalFolha : 0.0;
            int sBarMax = Math.max(8, Math.min(26, w - 62));
            int sBarLen = totalFolha > 0 ? (int) Math.round((soma * (double) sBarMax) / totalFolha) : 0;

            String rowStr = String.format(
                Locale.ROOT,
                "%-18s │ %2d func. │ %11s │ %5.1f%% ",
                ScreenBuffer.fit(setor, 18),
                qtd,
                formatMoney(soma),
                pctSetor
            );
            int ry = sectorY1 + 1 + i;
            buf.print(4, ry, rowStr, S_TEXT);
            buf.print(4 + rowStr.length(), ry, "█".repeat(Math.max(1, sBarLen)), S_CYAN);
        }

        // Bottom: Full Payroll Table (scrollable)
        int listY1 = sectorY2 + 1;
        int listY2 = h - 2;
        if (listY2 - listY1 >= 3) {
            buf.drawBox(2, listY1, w - 1, listY2,
                "Demonstrativo Individual da Folha (Roda do mouse ou ↑/↓ para rolar)", S_BORDER, S_TITLE);

            int dStart = listY1 + 1;
            int dEnd = listY2 - 1;
            lastVisibleReportRows = Math.max(1, dEnd - dStart + 1);

            buf.drawButton(w - 2, dStart, "▲", S_CYAN, "SCROLL_UP", 0);
            if (dEnd > dStart) {
                buf.drawButton(w - 2, dEnd, "▼", S_CYAN, "SCROLL_DOWN", 0);
            }

            for (int i = 0; i < lastVisibleReportRows; i++) {
                int idx = reportScrollOffset + i;
                if (idx >= todos.size()) {
                    break;
                }
                Funcionario f = todos.get(idx);
                String tipo = f instanceof Assalariado ? "Assalariado" : "Horista";
                String line = String.format(
                    "#%02d  %-22s  %-11s  %-15s  %-20s  %12s",
                    f.getId(),
                    ScreenBuffer.fit(f.getNome(), 22),
                    tipo,
                    ScreenBuffer.fit(f.getSetor(), 15),
                    ScreenBuffer.fit(f.getFuncao(), 20),
                    formatMoney(f.CalcularSalario())
                );
                buf.printClipped(4, dStart + i, w - 7, line, f instanceof Assalariado ? S_TEXT : S_CYAN);
            }
        }
    }

    private void drawFooter(ScreenBuffer buf) {
        int w = buf.getWidth();
        int h = buf.getHeight();
        String style = statusIsError ? S_STATUS_ERR : S_STATUS_OK;
        buf.fillRect(1, h, w, h, ' ', S_STATUS_BAR);
        buf.printClipped(2, h, w - 3, statusMessage, style);
    }

    // ==================== MODALS ====================

    private void drawFormModal(ScreenBuffer buf) {
        int w = buf.getWidth();
        int h = buf.getHeight();

        int modalW = Math.min(68, w - 4);
        int modalH = 17;
        int x1 = Math.max(2, (w - modalW) / 2);
        int y1 = Math.max(2, (h - modalH) / 2);
        int x2 = x1 + modalW - 1;
        int y2 = y1 + modalH - 1;

        buf.fillRect(x1, y1, x2, y2, ' ', S_MODAL_BG);
        String title = formIsEdit
            ? "Editar Funcionário (ID #" + formEditId + ")"
            : "Cadastrar Novo Funcionário (ID #" + formEditId + ")";
        buf.drawBox(x1, y1, x2, y2, title, S_MODAL_BORDER, S_YELLOW);

        // Row y1 + 2: Type Radio Buttons
        buf.print(x1 + 3, y1 + 2, "Tipo de Contrato:", S_BOLD);
        int rx = x1 + 22;
        String assalBtn = (!formIsHorista ? " (•) Assalariado " : " ( ) Assalariado ");
        String horBtn   = (formIsHorista  ? " (•) Horista "     : " ( ) Horista ");
        rx = buf.drawButton(rx, y1 + 2, assalBtn, !formIsHorista ? S_PILL_ACTIVE : S_BTN_NEUTRAL, "MODAL_TYPE_ASSAL", 0) + 2;
        buf.drawButton(rx, y1 + 2, horBtn, formIsHorista ? S_PILL_ACTIVE : S_BTN_NEUTRAL, "MODAL_TYPE_HOR", 0);

        int inputX = x1 + 22;
        int inputW = Math.max(18, modalW - 25);

        // Fields 0, 1, 2
        drawModalInput(buf, x1 + 3, y1 + 4, "Nome:", inputX, inputW, formFields[0].toString(), formFocusedField == 0, 0);
        drawModalInput(buf, x1 + 3, y1 + 6, "Setor:", inputX, inputW, formFields[1].toString(), formFocusedField == 1, 1);
        drawModalInput(buf, x1 + 3, y1 + 8, "Função:", inputX, inputW, formFields[2].toString(), formFocusedField == 2, 2);

        if (!formIsHorista) {
            drawModalInput(buf, x1 + 3, y1 + 10, "Salário Fixo (R$):", inputX, inputW, formFields[3].toString(), formFocusedField == 3, 3);
            buf.printClipped(inputX, y1 + 11, inputW, "Salário mínimo legal: R$ 1.621", S_MUTED);
        } else {
            drawModalInput(buf, x1 + 3, y1 + 10, "Valor Hora (R$):", inputX, inputW, formFields[3].toString(), formFocusedField == 3, 3);
            drawModalInput(buf, x1 + 3, y1 + 12, "Horas Trabalhadas:", inputX, inputW, formFields[4].toString(), formFocusedField == 4, 4);
        }

        // Validation error line
        if (!modalError.isEmpty()) {
            buf.printClipped(x1 + 3, y1 + 13, modalW - 6, "⚠ " + modalError, S_RED);
        }

        // Action buttons
        int btnY = y1 + 15;
        int bx = x1 + 3;
        bx = buf.drawButton(bx, btnY, " ✓ Salvar (Enter) ", S_BTN_PRIMARY, "MODAL_SUBMIT", 0) + 2;
        buf.drawButton(bx, btnY, " ✕ Cancelar (Esc) ", S_BTN_DANGER, "MODAL_CANCEL", 0);
    }

    private void drawModalInput(
        ScreenBuffer buf,
        int labelX,
        int y,
        String label,
        int inputX,
        int inputW,
        String value,
        boolean focused,
        int fieldIndex
    ) {
        buf.print(labelX, y, label, focused ? S_YELLOW : S_TEXT);
        String display = value + (focused ? "█" : "");
        String boxText = " " + ScreenBuffer.padRight(display, inputW - 2) + " ";
        buf.drawButton(inputX, y, boxText, focused ? S_INPUT_FOCUS : S_INPUT, "MODAL_FIELD", fieldIndex);
    }

    private void drawDeleteModal(ScreenBuffer buf) {
        int w = buf.getWidth();
        int h = buf.getHeight();

        int modalW = Math.min(60, w - 4);
        int modalH = 11;
        int x1 = Math.max(2, (w - modalW) / 2);
        int y1 = Math.max(3, (h - modalH) / 2);
        int x2 = x1 + modalW - 1;
        int y2 = y1 + modalH - 1;

        buf.fillRect(x1, y1, x2, y2, ' ', S_MODAL_BG);
        buf.drawBox(x1, y1, x2, y2, "Confirmar Exclusão", S_RED, S_RED);

        int innerW = modalW - 6;
        buf.printClipped(x1 + 3, y1 + 2, innerW, "Deseja realmente excluir este funcionário?", S_BOLD);
        buf.printClipped(x1 + 3, y1 + 4, innerW,
            "ID #" + deleteTargetId + " · " + deleteTargetName, S_YELLOW);
        buf.printClipped(x1 + 3, y1 + 5, innerW,
            deleteTargetRole + " · Salário: " + formatMoney(deleteTargetSalary), S_CYAN);

        int bx = x1 + 3;
        bx = buf.drawButton(bx, y1 + 8, " ✓ Confirmar Exclusão (Enter) ", S_BTN_DANGER, "DEL_CONFIRM", 0) + 2;
        buf.drawButton(bx, y1 + 8, " ✕ Cancelar (Esc) ", S_BTN_NEUTRAL, "MODAL_CANCEL", 0);
    }
}
