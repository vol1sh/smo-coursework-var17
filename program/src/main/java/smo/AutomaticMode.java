package smo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Автоматический режим ОР1 и оценка необходимого числа заявок по методичке. */
public final class AutomaticMode {
    static final double T = 1.643;
    static final double DELTA = 0.10;
    static final int PILOT = 100;
    static final int MAX_REQUESTS = 1_000_000;
    static final int MAX_RUNS = 20;

    private AutomaticMode() { }

    public record Trial(int requests, long seed, double probability, double required,
                        double relativeChange) { }
    public record Result(Simulation simulation, List<Trial> trials, boolean converged) { }

    /** Тот же движок, что и в пошаговом режиме, без промежуточного вывода. */
    public static Simulation runToEnd(Simulation simulation) {
        while (simulation.step()) { /* Выполняем особые события до опустошения системы. */ }
        return simulation;
    }

    /** N = t^2(1-p)/(p*delta^2); при p=0 относительная оценка не определена. */
    public static double requiredRequests(double p) {
        if (!Double.isFinite(p) || p < 0 || p > 1)
            throw new IllegalArgumentException("Вероятность должна быть от 0 до 1");
        if (p == 0) return Double.POSITIVE_INFINITY;
        return Math.ceil(T * T * (1 - p) / (p * DELTA * DELTA));
    }

    public static Result estimate(Simulation.Config base) {
        return estimate(base, MAX_REQUESTS, MAX_RUNS);
    }

    static Result estimate(Simulation.Config base, int limit, int maxRuns) {
        if (limit < PILOT || maxRuns < 1) throw new IllegalArgumentException("Неверные ограничения опыта");
        int count = PILOT;
        double previous = Double.NaN;
        List<Trial> trials = new ArrayList<>();
        Simulation last = null;
        for (int i = 0; i < maxRuns; i++) {
            long seed = base.seed() + i;
            var cfg = new Simulation.Config(base.sources(), base.devices(), base.bufferSize(),
                    base.lambda(), base.serviceMin(), base.serviceMax(), count, seed);
            last = runToEnd(new Simulation(cfg));
            var stats = last.getStatistics();
            double p = (double) stats.getTotalDropped() / stats.getTotalGenerated();
            double required = requiredRequests(p);
            double change = previous > 0 ? Math.abs(p - previous) / previous : Double.NaN;
            trials.add(new Trial(count, seed, p, required, change));
            // Помимо сравнения двух оценок проверяем достаточность объёма выборки.
            if (p > 0 && count >= required && change < DELTA)
                return new Result(last, List.copyOf(trials), true);
            if (count == limit) break;
            // При нулевых отказах или нестабильной оценке увеличиваем выборку.
            long next = (long) count * 2;
            if (Double.isFinite(required)) next = Math.max(next, (long) Math.min(required, limit));
            count = (int) Math.min(limit, next);
            previous = p;
        }
        return new Result(last, List.copyOf(trials), false);
    }

    private static String value(double number, boolean defined) {
        return defined ? String.format(Locale.ROOT, "%.4f", number) : "—";
    }

    public static void printTrials(Result result) {
        System.out.println("\nПОДБОР КОЛИЧЕСТВА ЗАЯВОК (точность 10%, доверительная вероятность 0.9)");
        System.out.printf("%4s %10s %20s %12s %15s %12s%n", "Опыт", "N", "Seed", "Pотк, %", "Расчёт N", "Изм., %");
        int i = 0;
        for (Trial t : result.trials()) {
            String required = Double.isFinite(t.required()) ? String.format(Locale.ROOT, "%.0f", t.required()) : "—";
            System.out.printf(Locale.ROOT, "%4d %10d %20d %12.4f %15s %12s%n", ++i, t.requests(), t.seed(),
                    t.probability()*100, required, value(t.relativeChange()*100, Double.isFinite(t.relativeChange())));
        }
        System.out.println(result.converged()
                ? "Критерий методички выполнен для общей вероятности отказа."
                : "Критерий точности не подтверждён: достигнут предел опытов или заявок.");
        if (result.trials().get(result.trials().size()-1).probability() == 0)
            System.out.println("Отказов не наблюдалось; относительную точность для Pотк = 0 оценить нельзя.");
        System.out.println("Оценка приближённая; не является гарантией точности всех показателей.");
    }

    public static void printSummary(Simulation sim) {
        if (!sim.isFinished()) throw new IllegalArgumentException("Сначала завершите моделирование");
        var s = sim.getStatistics();
        var c = sim.getConfig();
        System.out.println("\n================ ИТОГИ (ОР1) ================");
        System.out.printf(Locale.ROOT, "Источников: %d | Приборов: %d | Буфер: %d | λ: %.4f | Обслуживание: [%.4f; %.4f] | Seed: %d%n",
                c.sources(), c.devices(), c.bufferSize(), c.lambda(), c.serviceMin(), c.serviceMax(), c.seed());
        System.out.printf(Locale.ROOT, "Модельное время: %.4f | Шагов: %d%n", sim.getTime(), sim.getStepNumber());
        System.out.printf(Locale.ROOT, "Создано: %d | Обработано: %d | Отказы: %d (%.4f%%)%n",
                s.getTotalGenerated(), s.getTotalCompleted(), s.getTotalDropped(), s.failurePercent());
        System.out.println("\nХАРАКТЕРИСТИКИ ИСТОЧНИКОВ");
        System.out.printf("%-7s %9s %9s %9s %11s %11s %11s %11s %11s %11s%n",
                "Ист.", "Создано", "Обраб.", "Отказы", "Pотк, %", "Тсист", "Тож", "Тобсл", "Dож", "Dобсл");
        for (int i=0; i<c.sources(); i++) {
            boolean served = s.getCompletedCount(i)>0;
            System.out.printf(Locale.ROOT, "%-7s %9d %9d %9d %11s %11s %11s %11s %11s %11s%n",
                    "И"+(i+1), s.getGeneratedCount(i), s.getCompletedCount(i), s.getDroppedCount(i),
                    value(s.failurePercent(i), s.getGeneratedCount(i)>0), value(s.avgSystem(i), served),
                    value(s.avgWait(i), served), value(s.avgService(i), served),
                    value(s.waitVariance(i), served), value(s.serviceVariance(i), served));
        }
        System.out.println("Тсист — среднее время в системе; Тож — ожидание; Тобсл — обслуживание.");
        System.out.println("Dож и Dобсл — дисперсии. Времена и дисперсии рассчитаны по обслуженным заявкам.");
        System.out.println("— означает, что данных для расчёта нет.");
        System.out.println("\nХАРАКТЕРИСТИКИ ПРИБОРОВ");
        System.out.printf("%-10s %12s %12s %12s%n", "Прибор", "Обработано", "Кисп", "Загрузка, %");
        for (var d : sim.getManager().all()) {
            double utilization = d.utilization(sim.getTime());
            System.out.printf(Locale.ROOT, "П%-9d %12d %12.4f %12.4f%n", d.getId(), d.getServicedCount(), utilization, 100*utilization);
        }
        System.out.printf("\nБаланс: %d = %d + %d. Буфер пуст, все приборы свободны.%n",
                s.getTotalGenerated(), s.getTotalCompleted(), s.getTotalDropped());
        System.out.println("===============================================");
    }
}
