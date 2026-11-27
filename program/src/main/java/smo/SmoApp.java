package smo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Консольный пошаговый и автоматический интерфейс СМО (вариант 17). Без Swing и дополнительных библиотек. */
public final class SmoApp {
    private static final BufferedReader INPUT = new BufferedReader(
            new InputStreamReader(System.in, StandardCharsets.UTF_8));

    private Simulation.Config config = new Simulation.Config(2, 1, 2, 4.0, 2.0, 3.0, 12, 17);
    private Simulation simulation = new Simulation(config);

    private SmoApp() { }

    public static void main(String[] args) throws IOException {
        new SmoApp().run();
    }

    private void run() throws IOException {
        while (true) {
            System.out.println("\nСМО — вариант 17");
            System.out.println("1. Пошаговый режим");
            System.out.println("2. Автоматический режим");
            System.out.println("3. Настройки");
            System.out.println("0. Выход");
            System.out.print("Ваш выбор: ");
            String line = INPUT.readLine();
            if (line == null) return;
            switch (line.trim()) {
                case "1" -> stepByStep();
                case "2" -> automaticMenu();
                case "3" -> changeSettings();
                case "0", "q" -> {
                    System.out.println("Выход.");
                    return;
                }
                default -> System.out.println("Введите 1, 2, 3 или 0.");
            }
        }
    }

    private void stepByStep() throws IOException {
        simulation = new Simulation(config);
        printState();
        while (!simulation.isFinished()) {
            System.out.println("\nEnter — следующий шаг | a — завершить автоматически | r — сначала | 0 — меню");
            System.out.print("> ");
            String line = INPUT.readLine();
            if (line == null) return;
            switch (line.trim().toLowerCase(Locale.ROOT)) {
                case "", "n" -> {
                    simulation.step();
                    printState();
                }
                case "a" -> AutomaticMode.runToEnd(simulation);
                case "r" -> {
                    simulation = new Simulation(config);
                    printState();
                }
                case "0", "q" -> { return; }
                default -> System.out.println("Введите Enter, a, r или 0.");
            }
        }
        AutomaticMode.printSummary(simulation);
    }

    private void automaticMenu() throws IOException {
        while (true) {
            System.out.println("\nАВТОМАТИЧЕСКИЙ РЕЖИМ");
            System.out.println("1. Подбор количества заявок (точность 10%, вероятность 0.9)");
            System.out.println("2. Заданное количество заявок (" + config.maxRequests() + ")");
            System.out.println("0. Назад");
            System.out.print("Ваш выбор: ");
            String line = INPUT.readLine();
            if (line == null) return;
            switch (line.trim()) {
                case "1" -> {
                    System.out.println("Моделирование с подбором количества заявок...");
                    var result = AutomaticMode.estimate(config);
                    AutomaticMode.printTrials(result);
                    AutomaticMode.printSummary(result.simulation());
                    return;
                }
                case "2" -> {
                    simulation = AutomaticMode.runToEnd(new Simulation(config));
                    AutomaticMode.printSummary(simulation);
                    return;
                }
                case "0", "q" -> { return; }
                default -> System.out.println("Введите 1, 2 или 0.");
            }
        }
    }

    private void printState() {
        Simulation.StatisticsCollector statistics = simulation.getStatistics();
        System.out.println();
        System.out.println("======================================================");
        System.out.printf(Locale.ROOT,
                "Шаг %d | t = %s | Создано: %d | Обработано: %d | Отказы: %d (%.1f%%)%n",
                simulation.getStepNumber(), Simulation.fmt(simulation.getTime()),
                statistics.getTotalGenerated(), statistics.getTotalCompleted(),
                statistics.getTotalDropped(), statistics.failurePercent());
        System.out.println("Событие: " + simulation.getLastDescription());

        System.out.println();
        System.out.println("ИСТОЧНИКИ");
        System.out.printf("  %-8s %9s %9s %10s %12s%n",
                "Источник", "Создано", "Отказы", "Отказ %", "След. t");
        for (Simulation.Source source : simulation.getSources()) {
            int id = source.getId();
            System.out.printf(Locale.ROOT, "  %-8s %9d %9d %9.1f%% %12s%n",
                    "И" + id, statistics.getGeneratedCount(id - 1),
                    statistics.getDroppedCount(id - 1), statistics.failurePercent(id - 1),
                    Simulation.fmt(source.getNextGenerationTime()));
        }

        Simulation.RingBuffer buffer = simulation.getBuffer();
        System.out.println();
        System.out.printf("БУФЕР (%d/%d занято) | З: Б%d | В: Б%d%n",
                buffer.size(), buffer.capacity(), buffer.getWritePointer() + 1,
                buffer.getReadPointer() + 1);
        for (int index = 0; index < buffer.capacity(); index++) {
            Simulation.Request request = buffer.get(index);
            String position = "Б" + (index + 1);
            String mark = (index == buffer.getWritePointer() ? "З" : "")
                    + (index == buffer.getReadPointer() ? "В" : "");
            if (request == null) {
                System.out.printf("  %-5s %-15s %s%n", position, "свободно", mark);
            } else {
                System.out.printf("  %-5s заявка %-7s с t=%-10s %s%n",
                        position, request.label(), Simulation.fmt(request.getBufferEntryTime()), mark);
            }
        }

        System.out.println();
        System.out.println("ПРИБОРЫ");
        for (Simulation.Device device : simulation.getManager().all()) {
            if (device.isBusy()) {
                System.out.printf("  П%d: занят, заявка %s, освободится t=%s, обработано: %d%n",
                        device.getId(), device.getCurrentRequest().label(),
                        Simulation.fmt(device.getFinishTime()), device.getServicedCount());
            } else {
                System.out.printf("  П%d: свободен, обработано: %d%n",
                        device.getId(), device.getServicedCount());
            }
        }
        if (simulation.isFinished()) {
            System.out.println();
            System.out.println("МОДЕЛИРОВАНИЕ ЗАВЕРШЕНО. Все заявки обработаны или получили отказ.");
        }
        System.out.println("З — указатель записи, В — указатель выборки; 2.3 — третья заявка И2.");
        System.out.println("======================================================");
    }

    private void changeSettings() throws IOException {
        System.out.println("\nНАСТРОЙКИ (Enter — оставить значение, q — отмена)");
        try {
            int sources = readInt("Источников", config.sources());
            int devices = readInt("Приборов", config.devices());
            int buffer = readInt("Мест в буфере", config.bufferSize());
            double lambda = readDouble("Интенсивность источника (λ)", config.lambda());
            double min = readDouble("Обслуживание: от", config.serviceMin());
            double max = readDouble("Обслуживание: до", config.serviceMax());
            int maxRequests = readInt("Всего заявок", config.maxRequests());
            long seed = readLong("Seed (для повторения опыта)", config.seed());
            Simulation.Config newConfig = new Simulation.Config(
                    sources, devices, buffer, lambda, min, max, maxRequests, seed);
            config = newConfig;
            simulation = new Simulation(config);
            System.out.println("Параметры сохранены.");
        } catch (CancelSettings ignored) {
            System.out.println("Настройки не изменены.");
        } catch (IllegalArgumentException e) {
            System.out.println("Настройки не изменены: " + e.getMessage());
        }
    }

    private static String readValue(String label, String current) throws IOException {
        while (true) {
            System.out.printf("%s [%s]: ", label, current);
            String line = INPUT.readLine();
            if (line == null || line.trim().equalsIgnoreCase("q")) throw new CancelSettings();
            if (line.trim().isEmpty()) return current;
            return line.trim().replace(',', '.');
        }
    }

    private static int readInt(String label, int current) throws IOException {
        return Integer.parseInt(readValue(label, Integer.toString(current)));
    }

    private static long readLong(String label, long current) throws IOException {
        return Long.parseLong(readValue(label, Long.toString(current)));
    }

    private static double readDouble(String label, double current) throws IOException {
        return Double.parseDouble(readValue(label, Double.toString(current)));
    }

    private static final class CancelSettings extends RuntimeException { }
}
