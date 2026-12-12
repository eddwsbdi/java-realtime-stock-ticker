import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Scanner;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

// Real-Time Stock Ticker Simulator in Java
// Prices update in the background while you type commands.
public class StockTicker {

    record Quote(String symbol, double price) {}

    record Alert(String symbol, boolean above, double target) {
        boolean triggeredBy(double price) {
            return above ? price >= target : price <= target;
        }
    }

    // ---------------- Market: produces price updates ----------------
    static class Market {
        private final Map<String, Double> prices = new ConcurrentHashMap<>();
        private final Map<String, Double> openPrices = new ConcurrentHashMap<>();
        private final List<Consumer<Quote>> listeners = new CopyOnWriteArrayList<>();
        private final Random random = new Random();   // only used by the market thread

        Market() {
            Map<String, Double> start = Map.of(
                    "AAPL", 190.0, "GOOG", 140.0, "TSLA", 240.0,
                    "AMZN", 150.0, "MSFT", 370.0);
            prices.putAll(start);
            openPrices.putAll(start);
        }

        void subscribe(Consumer<Quote> listener) {
            listeners.add(listener);
        }

        Set<String> symbols() {
            return new TreeSet<>(prices.keySet());
        }

        Double price(String symbol) {
            return prices.get(symbol);
        }

        double changePercent(String symbol) {
            double open = openPrices.get(symbol);
            return (prices.get(symbol) - open) / open * 100;
        }

        // Random walk: each stock moves by about +/-1% per tick
        void tick() {
            for (String symbol : prices.keySet()) {
                double old = prices.get(symbol);
                double next = Math.max(1.0, old * (1 + random.nextGaussian() * 0.01));
                next = Math.round(next * 100) / 100.0;
                prices.put(symbol, next);
                Quote quote = new Quote(symbol, next);
                for (Consumer<Quote> listener : listeners) {
                    listener.accept(quote);
                }
            }
        }
    }

    // ---------------- Alerts: reacts to every price update ----------------
    static class AlertService implements Consumer<Quote> {
        private final List<Alert> alerts = new CopyOnWriteArrayList<>();

        void add(Alert alert) {
            alerts.add(alert);
        }

        List<Alert> list() {
            return List.copyOf(alerts);
        }

        @Override
        public void accept(Quote quote) {
            for (Alert alert : alerts) {
                if (alert.symbol().equals(quote.symbol()) && alert.triggeredBy(quote.price())) {
                    if (alerts.remove(alert)) {   // remove first so it only fires once
                        print(String.format(Locale.US, "%n*** ALERT: %s is %s %.2f (now %.2f) ***%n",
                                alert.symbol(), alert.above() ? "above" : "below",
                                alert.target(), quote.price()));
                    }
                }
            }
        }
    }

    // ---------------- Portfolio: virtual trading ----------------
    static class Portfolio {
        private final Market market;
        private final Map<String, Integer> holdings = new TreeMap<>();
        private double cash = 10_000.0;

        Portfolio(Market market) {
            this.market = market;
        }

        synchronized String buy(String symbol, int qty) {
            Double price = market.price(symbol);
            if (price == null) return "Unknown symbol.";
            double cost = price * qty;
            if (cost > cash) return String.format(Locale.US, "Not enough cash (need %.2f, have %.2f).", cost, cash);
            cash -= cost;
            holdings.merge(symbol, qty, Integer::sum);
            return String.format(Locale.US, "Bought %d %s at %.2f (total %.2f).", qty, symbol, price, cost);
        }

        synchronized String sell(String symbol, int qty) {
            Double price = market.price(symbol);
            if (price == null) return "Unknown symbol.";
            int owned = holdings.getOrDefault(symbol, 0);
            if (qty > owned) return "You only own " + owned + " shares of " + symbol + ".";
            cash += price * qty;
            if (owned == qty) holdings.remove(symbol); else holdings.put(symbol, owned - qty);
            return String.format(Locale.US, "Sold %d %s at %.2f (total %.2f).", qty, symbol, price, price * qty);
        }

        synchronized String summary() {
            StringBuilder sb = new StringBuilder("\n--- Portfolio ---\n");
            double total = cash;
            for (Map.Entry<String, Integer> e : holdings.entrySet()) {
                double value = market.price(e.getKey()) * e.getValue();
                total += value;
                sb.append(String.format(Locale.US, "%-6s x%-5d value %10.2f%n", e.getKey(), e.getValue(), value));
            }
            sb.append(String.format(Locale.US, "Cash: %.2f%nTotal value: %.2f (%+.2f since start)%n",
                    cash, total, total - 10_000.0));
            return sb.toString();
        }
    }

    // ---------------- Helpers ----------------
    private static final Map<String, Double> lastShown = new ConcurrentHashMap<>();
    private static final Set<String> watched = ConcurrentHashMap.newKeySet();

    // Print whole blocks at once so output from different threads doesn't interleave
    private static synchronized void print(String text) {
        System.out.print(text);
        System.out.flush();
    }

    private static void showWatchlist(Market market) {
        if (watched.isEmpty()) return;
        StringBuilder sb = new StringBuilder("\n--- Live prices ---\n");
        for (String symbol : new TreeSet<>(watched)) {
            double price = market.price(symbol);
            double previous = lastShown.getOrDefault(symbol, price);
            String arrow = price > previous ? "^" : price < previous ? "v" : "-";
            lastShown.put(symbol, price);
            sb.append(String.format(Locale.US, "%-6s %8.2f  %s  %+6.2f%% today%n",
                    symbol, price, arrow, market.changePercent(symbol)));
        }
        print(sb.toString());
    }

    // Wraps a task so an exception doesn't silently cancel the scheduled job
    private static Runnable safe(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException ex) {
                print("Background error: " + ex.getMessage() + "\n");
            }
        };
    }

    private static void help() {
        print("""

                Commands:
                  prices                        show all prices
                  watch <SYM> / unwatch <SYM>   live updates every 3 seconds
                  alert <SYM> above|below <p>   notify when the price crosses p
                  alerts                        list active alerts
                  buy <SYM> <qty>               buy shares
                  sell <SYM> <qty>              sell shares
                  portfolio                     show cash and holdings
                  help, quit
                """);
    }

    // ---------------- Main ----------------
    public static void main(String[] args) throws InterruptedException {
        Market market = new Market();
        AlertService alertService = new AlertService();
        Portfolio portfolio = new Portfolio(market);
        market.subscribe(alertService);

        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
        scheduler.scheduleAtFixedRate(safe(market::tick), 0, 1, TimeUnit.SECONDS);
        scheduler.scheduleAtFixedRate(safe(() -> showWatchlist(market)), 3, 3, TimeUnit.SECONDS);

        print("Real-Time Stock Ticker (virtual cash: 10000.00)\n");
        print("Symbols: " + String.join(", ", market.symbols()) + "\n");
        help();

        Scanner in = new Scanner(System.in);
        boolean running = true;
        while (running && in.hasNextLine()) {
            String[] p = in.nextLine().trim().split("\\s+");
            String cmd = p[0].toLowerCase();
            String sym = p.length > 1 ? p[1].toUpperCase() : "";

            try {
                switch (cmd) {
                    case "" -> { }
                    case "help" -> help();
                    case "prices" -> {
                        StringBuilder sb = new StringBuilder("\n");
                        for (String s : market.symbols()) {
                            sb.append(String.format(Locale.US, "%-6s %8.2f  %+6.2f%%%n",
                                    s, market.price(s), market.changePercent(s)));
                        }
                        print(sb.toString());
                    }
                    case "watch" -> {
                        if (market.price(sym) == null) print("Unknown symbol.\n");
                        else { watched.add(sym); print("Watching " + sym + "\n"); }
                    }
                    case "unwatch" -> {
                        watched.remove(sym);
                        print("Stopped watching " + sym + "\n");
                    }
                    case "alert" -> {
                        if (p.length != 4 || market.price(sym) == null
                                || !(p[2].equalsIgnoreCase("above") || p[2].equalsIgnoreCase("below"))) {
                            print("Usage: alert <SYM> above|below <price>\n");
                        } else {
                            alertService.add(new Alert(sym, p[2].equalsIgnoreCase("above"),
                                    Double.parseDouble(p[3])));
                            print("Alert set.\n");
                        }
                    }
                    case "alerts" -> {
                        List<Alert> list = alertService.list();
                        if (list.isEmpty()) print("No active alerts.\n");
                        for (Alert a : list) {
                            print(String.format(Locale.US, "%s %s %.2f%n",
                                    a.symbol(), a.above() ? "above" : "below", a.target()));
                        }
                    }
                    case "buy", "sell" -> {
                        if (p.length != 3) { print("Usage: " + cmd + " <SYM> <qty>\n"); break; }
                        int qty = Integer.parseInt(p[2]);
                        if (qty <= 0) { print("Quantity must be positive.\n"); break; }
                        print((cmd.equals("buy") ? portfolio.buy(sym, qty) : portfolio.sell(sym, qty)) + "\n");
                    }
                    case "portfolio" -> print(portfolio.summary());
                    case "quit" -> running = false;
                    default -> print("Unknown command. Type 'help'.\n");
                }
            } catch (NumberFormatException ex) {
                print("Invalid number.\n");
            }
        }

        scheduler.shutdownNow();
        scheduler.awaitTermination(2, TimeUnit.SECONDS);
        print(portfolio.summary());
        print("Market closed. Goodbye!\n");
    }
}
