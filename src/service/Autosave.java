package src.service;

import src.manager.Folha;
import src.persistent.FuncionarioRepository;

import java.io.IOException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

//import java.time.LocalTime;
//import java.time.format.DateTimeFormatter;

public class Autosave {

    private static final int INTERVALO_SEGUNDOS = 30;

    private final Folha folha;
    private final FuncionarioRepository repository;

    private ScheduledExecutorService executor;


    // CONSTRUTOR
    public Autosave(
        Folha folha,
        FuncionarioRepository repository
    ) {
        this.folha = folha;
        this.repository = repository;
    }


    // INICIA O AUTOSAVE
    public void iniciar() {

        executor = Executors.newSingleThreadScheduledExecutor();

        executor.scheduleAtFixedRate(
            this::salvar,
            INTERVALO_SEGUNDOS,
            INTERVALO_SEGUNDOS,
            TimeUnit.SECONDS
        );

        System.out.println(
            "[Auto-save]" + INTERVALO_SEGUNDOS + " segundos.");}


    // TAREFA EXECUTADA PELA THREAD
    private void salvar() {

        try {

            repository.salvarTodos(
                folha.getFuncionarios()
            );

            /*String horario = LocalTime.now().format(
                DateTimeFormatter.ofPattern("HH:mm:ss")
            );*/

            System.out.println(
                "[Auto-save]");

        } catch (IOException e) {

            System.out.println(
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

        System.out.println("[Auto-save] Encerrado.");
    }
}