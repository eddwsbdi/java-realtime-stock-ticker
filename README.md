# Java Real-Time Stock Ticker

A console stock market simulator written in Java. Prices change every second on a background thread while you type commands to watch stocks, set alerts, and trade with virtual money.

## Features
- Five simulated stocks with random-walk price movement
- Live watchlist that refreshes every 3 seconds with up/down arrows
- Price alerts that fire the moment a price crosses your target
- Virtual portfolio starting with 10,000.00 in cash
- Buy and sell shares at the current price
- Portfolio summary with profit or loss

## Requirements
- Java 17 or newer

## How to Run
```bash
javac StockTicker.java
java StockTicker
```

## Commands
| Command | Description |
|---------|-------------|
| `prices` | Show all current prices |
| `watch <SYM>` / `unwatch <SYM>` | Start or stop live updates for a stock |
| `alert <SYM> above\|below <price>` | Notify when the price crosses a value |
| `alerts` | List active alerts |
| `buy <SYM> <qty>` | Buy shares |
| `sell <SYM> <qty>` | Sell shares |
| `portfolio` | Show cash, holdings, and total value |
| `help` / `quit` | Show help or exit |

## Example
```
> watch TSLA
Watching TSLA
> alert TSLA above 245
Alert set.

--- Live prices ---
TSLA     243.87  ^   +1.61% today

*** ALERT: TSLA is above 245.00 (now 245.62) ***
> buy AAPL 10
Bought 10 AAPL at 191.40 (total 1914.00).
```

## How It Works
```
Market thread (every 1 s) --> price update --> AlertService (listener)
                                          \--> prices map (read by commands)
Display task (every 3 s) --> prints watchlist
Main thread --> reads your commands --> Portfolio (synchronized)
```

## Concepts Used
- `ScheduledExecutorService`
- Observer pattern with `Consumer<Quote>` listeners
- `ConcurrentHashMap` and `CopyOnWriteArrayList`
- `synchronized` for consistent trades
- Records, text blocks, and switch expressions

## Project Structure
```
java-realtime-stock-ticker/
├── StockTicker.java
└── README.md
```

## Possible Improvements
- Load symbols and starting prices from a config file
- Save the portfolio between runs
- Add limit orders
- Draw live price charts with JavaFX or Swing
- Unit tests for `Portfolio` and `Alert`
