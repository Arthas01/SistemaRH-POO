package src.service;

import src.manager.Folha;
import src.persistent.FuncionarioRepository;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class Autosave {

    private static final int INTERVALO_SEGUNDOS = 30;
    private static final DateTimeFormatter HORA_FMT =
        DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Folha folha;
    private final FuncionarioRepository repository;
    private final Consumer<String> logger;

    private ScheduledExecutorService executor;

    // CONSTRUTOR PADRÃO (COMPATÍVEL COM CLI ORIGINAL)
    public Autosave(
        Folha folha,
        FuncionarioRepository repository
    ) {
        this(folha, repository, System.out::println);
    }

    // CONSTRUTOR COM LOGGER CUSTOMIZADO (USADO PELA TUI)
    public Autosave(
        Folha folha,
        FuncionarioRepository repository,
        Consumer<String> logger
    ) {
        this.folha = folha;
        this.repository = repository;
        this.logger = logger != null ? logger : msg -> {};
    }

    // INICIA O AUTOSAVE
    public void iniciar() {

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SistemaRH-Autosave");
            t.setDaemon(true);
            return t;
        });

        executor.scheduleAtFixedRate(
            this::salvar,
            INTERVALO_SEGUNDOS,
            INTERVALO_SEGUNDOS,
            TimeUnit.SECONDS
        );

        logger.accept(
            "[Auto-save] Ativo (a cada " + INTERVALO_SEGUNDOS + "s)"
        );
    }

    // TAREFA EXECUTADA PELA THREAD
    private void salvar() {

        try {

            repository.salvarTodos(
                folha.getFuncionarios()
            );

            String horario = LocalTime.now().format(HORA_FMT);
            logger.accept("[Auto-save] Salvo às " + horario);

        } catch (IOException e) {

            logger.accept(
                "[Auto-save] Erro ao salvar: " + e.getMessage()
            );
        }
    }

    // ENCERRA A THREAD E SALVA OS DADOS
    public void encerrar() {

        if (executor != null) {

            executor.shutdown();

            try {

                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {

                    executor.shutdownNow();

                    executor.awaitTermination(5, TimeUnit.SECONDS);
                }

            } catch (InterruptedException e) {

                executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        // Salvamento final
        salvar();

        logger.accept("[Auto-save] Encerrado.");
    }
}
