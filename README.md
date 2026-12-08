# NetSpeed Meter

Windows desktop network speed monitor for a college hackathon. It is a real JavaFX application: live download and upload Mbps come from Windows adapter byte counters (`Get-NetAdapterStatistics`), not placeholder numbers.

## Stack

- Java 21
- JavaFX 21
- Apache Maven 3.9 or later
- CSS for the dark operations dashboard

## Features

- Reads **actual** received/sent bytes from Windows NICs
- Converts successive samples into **download and upload Mbps**
- Live throughput graph of collected measurements
- **Ping** via Windows `ping.exe` (default `8.8.8.8`)
- Active adapter: name, description, MAC, IPv4, link speed, status, byte counters
- **Start / Stop** monitoring without freezing the UI
- Saves a local SQLite speed history, with a **History** view for recent measurements
- Clean shutdown of background threads and child processes
- Bounds graph history to the most recent 90 measurements

## Installation (from source)

1. Windows 10 or 11
2. Install **JDK 21** and add it to `PATH` (`java -version` should show 21)
3. Install **Apache Maven 3.9 or later** and add it to `PATH` (`mvn -version`)
4. Open a terminal in this project folder. Maven downloads the SQLite JDBC driver.

Verify the build:

```bat
mvn clean verify
```

This runs the cross-platform unit and SQLite integration tests. The Windows-only
checks that call PowerShell or `ping.exe` run only on Windows; the rate
calculation, ping-output parsing, monitoring lifecycle, and database tests run
on any supported development platform.

## Run from Maven

```bat
mvn javafx:run
```

Click **Start monitoring**. The first tick calibrates counters; later ticks show real Mbps. Generate traffic (browser, download) to see the graph move. **Stop** ends sampling. Closing the window shuts the monitor down.

While monitoring, one measured sample is saved to SQLite every five seconds. Use **History** to view recent saved samples. The database is stored in `%LOCALAPPDATA%\NetSpeedMeter\network-history.db` on Windows.

## Run the Windows package

After `mvn clean verify` (which includes `package`), the portable folder is:

`target\NetSpeedMeter-windows\`

Double-click `NetSpeedMeter.bat`, or from a terminal:

```bat
target\NetSpeedMeter-windows\NetSpeedMeter.bat
```

That folder contains:

- `network-speed-meter-1.0.0.jar` — application
- `javafx\` — JavaFX 21 Windows modules
- `sqlite-jdbc-*.jar` — JDBC driver used for local history
- `NetSpeedMeter.bat` — launcher (uses JDK 21 `java` on PATH)

If `jpackage` is available, you can also build a native app-image:

```bat
mvn -q package
jpackage --type app-image --name NetSpeedMeter --dest target\dist --input target\NetSpeedMeter-windows --main-jar network-speed-meter-1.0.0.jar --class-path sqlite-jdbc-3.54.1.0.jar --main-class com.netspeedmeter.App --module-path target\NetSpeedMeter-windows\javafx --add-modules javafx.controls,javafx.graphics,javafx.base
```

Then run `target\dist\NetSpeedMeter\NetSpeedMeter.exe`. This needs a JDK that includes `jpackage` (JDK 21). WiX is only required for `.msi` installers, not for `app-image`.

## How speed is calculated

The app records `ReceivedBytes` and `SentBytes` per adapter, then:

`Mbps = (deltaBytes * 8) / elapsedSeconds / 1_000_000`

Download and upload are the sum of those deltas across adapters. The adapter with the largest byte delta is shown as active.

## Project structure

- `monitor/NetworkSampler` defines the sampling contract. `WindowsNetworkSampler`
  implements it, and `MonitorService` uses that interface so the scheduler can
  be tested with a deterministic sampler.
- `PingClient` and `PingProbe` separate ping behavior from the monitoring
  scheduler. `App` extends JavaFX `Application` and delegates window content to
  `DashboardView`.
- SQL and process failures use checked or runtime exceptions and are reported
  through the dashboard's error listener instead of being silently ignored.
- The scheduler runs sampling, ping, and adapter refresh on named background
  threads. Start and stop are synchronized, listener references are safely
  published, and callback errors do not cancel future scheduled work.
- `RollingWindow<T>` is a bounded generic collection used by the graph; typed
  records represent adapters, ping results, and speed measurements.
- `DatabaseManager` owns the JDBC SQLite connection. `SpeedSampleRepository`
  creates the table and index, uses prepared statements, limits history reads,
  and supports saving, reading, and clearing measurements.

Database connectivity is local and does not require a separate database server.
The connection is created on first use and closed when the application exits.

## Notes

- Requires PowerShell (`Get-NetAdapterStatistics`), which ships with Windows.
- Ping uses ICMP via `ping.exe`. Blocked ICMP is shown as timeout, not a fake 0 ms.
- Speeds are **interface utilization**, not a speed-test to a remote server.
