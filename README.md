# Traffic Lab Web (Verkehrs-Lab)

## From a source checkout

This repository excludes compiled binaries and generated map data. Install JDK 21+, run `./build.sh` (Windows: `build.bat`), optionally run `./build-rust.sh`, and start with `./launch.sh` (Windows: `launch.bat`). Open http://127.0.0.1:8080/ and import an OSM PBF via the World library. Alternatively, convert an extract directly using the CLI described below. References to the bundled Vechta world refer to the original distribution archive; it is not included in this source checkout.

A Java 21+ local server with the earlier Traffic Lab HTML/CSS and adapted browser WebGL/Canvas renderer. It reuses the native Java OSM converter, road graph, routing and simulation core. The client never advances car or traffic-light simulation state; it renders and interpolates server snapshots.

## Start

Extract the complete archive. Linux/macOS: `./launch.sh`; Windows: `launch.bat`.
Open **http://127.0.0.1:8080/** in Chrome or Firefox. The included Vechta world loads automatically. Stop the server with Ctrl+C. A JDK 21+ is required only for rebuilding, Java 21+ for running. No Node.js, Maven, LWJGL or external JavaScript libraries are required.

The server binds to loopback only. It is designed for one controlling browser and one shared world, not public internet hosting or independent multiplayer. Closing the browser does not stop the simulation. Pause before leaving if desired.

## Environment configuration

The Java entry point automatically reads a UTF-8 `.env` file from the working directory at startup (the launch scripts use the project directory). Copy `.env.example` to `.env` and set `PORT=9090`, for example. Port precedence is explicit `--port`, inherited process environment `PORT`, `.env` `PORT`, then 8080. Port 0 requests an ephemeral port; malformed or out-of-range values are rejected. The HTTP listener remains loopback-only. Existing `TRAFFIC_COMPUTE` and `TRAFFIC_CONVERTER` executable overrides also accept dotenv values, with inherited environment taking precedence. The parser supports blank lines, comments, optional `export`, single/double quotes, and common double-quoted escapes; it never executes shell commands or expands variables. Other dotenv keys are parsed but are not injected into the JVM or child-process environment. The file is optional and ignored by Git. Changes take effect after restart.

## Create a world

Click **World library**, choose an `.osm.pbf` file, name the world, choose converter RAM, and select Create world. The file is uploaded to the local Java server on disk, converted in a separate Java process, and registered in `worlds/`. The conversion log and cancel control are in the menu. Cancellation applies to the conversion process, not the initial file upload. A completed world is opened automatically. Large extracts require enough disk for the input, temporary index and converted output.

Alternatively, convert directly (recommended for very large maps):

```sh
java -Xmx4g -jar traffic-web.jar convert niedersachsen.osm.pbf niedersachsen-world
java -Xmx6g -jar traffic-web.jar serve --world niedersachsen-world --port 8080
```

Or place a converted map directory inside `worlds/` and open it from the library. `--library /path/to/worlds` changes the library folder. `--world /path/to/world` selects a map at startup. The supplied Vechta map includes the rectangular OSM extract and surrounding towns, not just the administrative boundary.

## Architecture

- Java `Server`: fixed 20 Hz simulation clock, HTTP API, SSE snapshot transport, conversion jobs.
- `Convert` and `Pbf`: local OSM PBF parsing and conversion.
- `World`: compact in-memory road graph, 1 km scenery tiles loaded from disk with bounded cache.
- `Routing`: shared reverse-Dijkstra route fields for individual/fleet goals, races and radius-based city driving.
- `Simulation`: authoritative AI, signals, stop/yield handling, wrecks, manual driving, collision handling and fleet state.
- `web/index.html`: adapted original interface. `web/client.js`: WebGL/Canvas renderer, camera, inputs, interpolation, tile requests, map, UI.

Transport: same-origin HTTP, gzip-compressed JSON tiles, SSE state at 10 Hz in driving views and 4 Hz in overview. `/api/view` sets the subscription region; selected vehicles are included regardless of distance. `/api/tile` streams four map levels (1 km detailed geometry, 4 km local road network, 16 km main roads, 64 km strategic roads). Map labels are ranked by OSM settlement type, filtered by zoom, and placed without overlapping other label boxes. Existing three-column towns.tsv files still load with collision-aware fallback labels; newly converted worlds have a fourth settlement-rank column. `/api/search` performs offline address lookup on Java. `/api/command` accepts commands (POST, `X-Traffic-Client: traffic-lab`). The browser keeps a bounded tile cache and reuses a static map layer between frames. All road graph, traffic rules and route calculations stay server-side.

## Build / test

`./build.sh` or `build.bat` compiles and packages Java + HTML/JS resources into `traffic-web.jar`. Run `python3 tests/smoke.py` against a running server to check metadata, tile contents, address lookup, race assignment without teleportation, release and manual driving. This changes live simulation settings; use a test instance.

## Limits

The Java simulation was reused, not a byte-for-byte port of the earlier JS engine. Some traffic and collision behaviour remains simplified, particularly defensive avoidance, rural overtaking, traffic-law details and building geometry. The renderer is adapted rather than an identical copy; Overview is a zoomed-out 2D map, Follow is a chase camera, and some inspector fields are unavailable. Signal timings are simulated; turn restrictions are supported for common via-node relations, but not every OSM restriction variant. Terrain is not measured. One shared manual vehicle and shared fleet controls; no authentication for local use. All traffic is still simulated on the server even when outside the view; statewide graph memory, 10,000-car throughput and full Niedersachsen conversion are unbenchmarked. Full browser end-to-end testing was blocked by the local URL policy of the test environment. Server API smoke checks and Java/JS compilation passed.

Map data © OpenStreetMap contributors, ODbL: https://www.openstreetmap.org/copyright. Derived map data is distributed under ODbL.

## German traffic-rule update

The Java backend now arbitrates junctions before movement using incoming approaches, anticipated arrival times, sign priority and a conservative one-vehicle conflict-area reservation. Ordinary AI follows right-before-left at equal-priority unsigned junctions, yields to oncoming traffic on left turns, obeys STOP/yield controls, gives priority to circulating roundabout traffic and motorway mainline traffic, waits for a clear exit, and obeys the four-phase German traffic-light sequence. Speed-limit compliance, lane discipline, overtaking-prohibition tags, turn indicators and brake-light state are handled by Java. Race/reckless profiles still ignore traffic signals and stop/yield rules while retaining conflict and exit-clearance checks; mapped direction and turn restrictions remain in force.

The updated converter retains directional sign and speed-limit tags, explicit `priority_road`, overtaking-prohibition and motorway-link tags, and supported OSM via-node `no_*` / `only_*` motorcar turn restrictions. It writes `restrictions.tsv` in addition to the existing TRJ1 files. Routing uses an incoming-edge-aware shared route field when these restrictions exist. The supplied Vechta world has been reconverted. Older worlds remain compatible; their missing directional/priority/restriction tags cannot be recovered without importing the source PBF again. To upgrade your own map, create a new world using the same PBF; do not overwrite an existing world in place. Preserve `worlds/` when updating the JAR.

Limitations: this is a passenger-car traffic approximation, not the complete StVO. Actual signal programs, unmapped signs, ambiguous sign directions, via-way restrictions, conditional rules, lane-specific restrictions, terrain-dependent sight distance, pedestrian/cyclist/rail/emergency-vehicle interactions and Rettungsgasse are not fully implemented. Intersections still use conservative single-vehicle reservations; mini-roundabouts are not modeled with independent circulating lanes. Unrestricted motorway speed is approximated with a 130 km/h target. Some defaults and topology-derived priorities are estimates. No safety guarantee is made.

Tests: `javac -cp bin -d bin tests/RulesTest.java && java -cp bin RulesTest` after a build exercises deterministic right-of-way, stop, roundabout, merging, signal, blocked-exit and routing scenarios. Actual Vechta PBF conversion recovered 652 restricted approaches (counter sums only/prohibited approach groups). HTTP smoke and label-layout tests passed on the upgraded map. The browser's graphical display was not end-to-end tested for this update.

## Simulation speed

Use the 1×, 2×, 4× and 10× presets in Simulation speed, or the 0.25–10× slider. Java advances the same 50 ms physics steps at the selected rate; AI, manual driving, rules, signals, race timers, wreck cleanup and automatic daylight all use simulation time. The UI shows the measured wall-clock multiplier. Under heavy load, bounded time debt and limited batches allow the server to fall below the requested multiplier rather than skipping physics steps or accumulating unbounded backlog. Pausing discards time debt; resuming does not fast-forward. Existing worlds do not need reconversion.

## Pedestrians and bicycles

The server simulates independent walking and cycling agents in addition to the car fleet. The default population is 160 pedestrians and 80 cyclists; each can be set independently from 0 to 5,000. The `New spawns near selected town` button concentrates subsequent spawns within approximately 3 km of the town selected under Region & daylight. It does not move existing agents. The `Whole region` button restores regional spawning. Use the time-of-day control and automatic daylight progression to change routine phases. Agents have stable simulated home, work/school, shopping and leisure anchors on the local network and choose connected routes to them, with dwell times and occasional local errands. Walking and cycling speeds vary by individual.

New conversions write `active-nodes.bin` and `active-edges.bin` as a separate, mode-aware graph. It includes eligible road segments, OSM footways/cycleways, mapped crossings, access and bicycle direction tags. This does not change the motor-car routing graph. Old worlds still work using approximate roadside routes; reconvert from the original PBF for dedicated paths, crossings and additional tags. The bundled Vechta map is already upgraded. Separate path geometry is streamed in detailed map tiles. The SSE snapshot includes road-user positions, headings, speeds, activity/status, live counts and target counts. Browser animation is visual interpolation only.

Cars slow for cyclists and pedestrian conflicts, and the simulator has a close-contact movement guard. Crossing agents check approaching cars, mapped signal phases and available gaps; cyclists also use mapped road signals and stop/yield controls. These are simplified traffic interactions, not a complete implementation of German pedestrian/cyclist rules or injury physics. Destinations are synthetic network anchors, not verified workplaces, schools or shops; access restrictions, crossing signal synchronization, sidewalks, lane-specific rules, elevation, and conflict handling are approximate. Full statewide memory/throughput and browser rendering have not been benchmarked. Existing car fleet commands and racing affect cars only; pedestrian/cyclist routines continue during races. All road users use fixed simulation steps and pause/speed controls.

After building, run `javac -cp bin -d bin tests/ActiveTravelTest.java && java -cp bin ActiveTravelTest vechta-world` for local tests on the included upgraded map.

### Automatic traffic-jam recovery

Enabled by default, with a 90 simulated-second stationary threshold (adjustable from 30 to 600 seconds in Traffic events). The Java server samples waiting cars once per simulation second and follows their recorded car-to-car dependencies, including a blocked junction exit, intersection reservation, priority conflict or stopped lead vehicle. It recovers the stationary head of a queue, or one participant in a circular deadlock, rather than resetting all waiting traffic. Legitimate waits for red lights, STOP controls, pedestrians, cyclists and the manual car are protected. Moving vehicles are not recovery candidates.

Recovery explicitly relocates the selected AI car to a checked, unoccupied road away from the blockage. Its ID is preserved; unfinished non-race routes are preserved, and an arrived vehicle blocking traffic returns to regional roaming. A recovered racer is marked DNF and returns as non-racing traffic, so it cannot gain a shortcut. Race wreck cleanup remains separate. Recovery is skipped when no suitable spawn can be found. The browser receives a respawn generation counter to avoid interpolating the car across the map. The control panel shows the recovery count and latest culprit/reason. No world reconversion is required.

This is a heuristic deadlock detector, not a proof of gridlock: short or moving queues, manual-car blockages and waits for active-travel users are deliberately left alone. All thresholds follow simulation time, including pause and accelerated modes.

Run the regression tests after building:

```sh
javac -cp bin -d /tmp/traffic-tests tests/*.java
java -cp bin:/tmp/traffic-tests JamRecoveryTest
```

### Junction queue hotfix
- Only the front car of each incoming approach competes for a junction. Reservations are acquired when the car crosses the junction node, and expire when it clears the conflict area.
- Tagged traffic-control nodes are included in approach planning. Stationary outgoing vehicles are considered in conflict checks; the following-distance movement cap prevents braking inertia from compressing a queue.
- Jam recovery can detect persistent overlapping stationary vehicle bodies even when a protected-wait status conceals the underlying blockage. Normal non-overlapping red-light queues remain protected.
- No map format changes. Replace `traffic-web.jar` and restart the server.
- Run `JunctionQueueTest` alongside `RulesTest`, `JamRecoveryTest`, and `ActiveTravelTest` for regression coverage. The exact screenshot junction and graphical browser session were not reproduced.

### Server-side native file picker

In **World library**, enter the world name and converter memory, then click **Browse server drive & create**. The Java server opens an AWT native file-selection dialog on its own desktop. Select a readable `.pbf` file to start conversion directly from that path. Nothing is uploaded or copied into the upload directory; the source is read-only and is never deleted. The resulting world is still saved in the configured world library (default `worlds/`). Browser **Upload & create** remains available. Cancel the file dialog or use **Cancel conversion** to stop an import; the temporary conversion directory is cleaned up. A completed world is registered and opened as before. No map format changes.

The native dialog requires a graphical desktop session accessible to the Java process. If running headless, as a service, in Docker without display access, or over SSH without a usable desktop, use the browser upload or `java -Xmx4g -jar traffic-web.jar convert /path/to/map.osm.pbf worlds/MyMap` instead (choose a new output directory), then refresh the world library. The dialog opens on the **server**, not on the browser client. Desktop focus may require switching to the Java window. Native dialog appearance depends on the platform. The endpoint remains local-only with the existing UI POST header requirement.

Validation: Java and JavaScript compilation; graphical Linux/Xvfb dialog opening and cancellation; direct conversion of the Vechta source with unchanged SHA-256 and no temporary upload; existing traffic-rule, junction and recovery tests. Windows/macOS dialog behavior and full browser-to-native selection are not verified. To repeat the local tests, compile `tests/LocalImportTest.java` against `bin` and run with a valid PBF path (under `xvfb-run` on headless Linux for the dialog test).

## Native Rust converter (source release)

The Java simulation server and browser UI stay unchanged in architecture. Map import now supports **Auto**, **Rust**, and **Java**. Auto prefers the installed Rust converter; Java remains available and is used automatically if Rust is absent or cannot be launched. A Rust conversion that starts but fails is reported as an error (no silent retry over partial output).

The native source is in `rust-converter/`. Rust/Cargo and access to crates.io are required for its initial build. On macOS, `brew install rust` is one option; on Linux or Windows, use your package manager or https://rustup.rs/. Then:

```sh
./build-rust.sh
./launch.sh
```

On Windows, run `powershell -File build-rust.ps1` and then `launch.bat`. The build script copies the host-native executable to `native/traffic-converter` (or `.exe`). Java also discovers the release executable in `rust-converter/target/release/` and an administrator-specified `TRAFFIC_CONVERTER` environment variable. Nothing is downloaded by the server, and the browser cannot supply an executable path. The binary must be built for the server's own architecture, not the browser's architecture.

In World library, choose an engine and optionally the number of Rust threads (0 = automatic, up to 16 by default). Both **Browse server drive & create** and **Upload & create** use that selection. The conversion log reports the engine and process ID. Cancellation still terminates the child converter and cleans its staging directory. Existing maps do not need reconversion. If the server is already installed, copy the new JAR plus the built `native/` directory next to it and restart.

Standalone usage (new output directory):

```sh
native/traffic-converter /path/to/niedersachsen.osm.pbf worlds/Niedersachsen --threads 8 --memory-mb 4096
```

Or through the JAR, which accepts `--backend auto|rust|java`, `--threads N`, and `--memory-gb N`:

```sh
java -jar traffic-web.jar convert niedersachsen.osm.pbf worlds/Niedersachsen --backend rust --threads 8 --memory-gb 4
```

The Rust implementation reads raw/zlib OSM PBF blobs with a bounded, ordered Rayon pipeline. It decodes PBF blocks and resolves node references in parallel, uses a memory-mapped temporary 20-byte/node index with sparse anchors, and buffers scenery records per tile. The ordered output stage assigns deterministic road IDs and preserves via-node turn restrictions, directional controls, road flags, addresses, town classifications, trees, approximate buildings, land cover and active-travel graphs in TRJ1. It expects node IDs to be strictly sorted, as the Java converter does. It does not add unsupported OSM relation types or terrain elevation. The Rust memory setting is a **soft buffer budget**, not a process RAM limit; road/active-travel ID maps, decoded blobs and the operating system's file cache also consume memory. The Java server still needs sufficient RAM to load a full statewide world.

### Verification status

This distribution includes Rust **source only**, not a compiled Rust binary. The current build environment has neither Rust/Cargo nor access to dependency downloads. Consequently the native source has not been compiled, its output has not been compared with Java, and no Rust speedup is measured. The Java server/JAR and JS syntax have been checked. Java-to-Java comparison on Vechta against the prior optimized converter passed for road/active-travel graphs, names, 107,910 address records, 110 towns, turn restrictions and 2,533 scenery tiles. Rule, junction, jam recovery, active travel and direct-import tests passed. Native-process selection and direct import were exercised using a test-double executable that delegates to Java; this is not a Rust conversion test.

Before using Rust for Niedersachsen, build it on the target machine and run the real compatibility check with a small extract (the original Vechta PBF is ideal):

```sh
./tests/check-rust.sh /absolute/path/to/vechta.osm.pbf
```

The check builds both converters, converts the same map into two temporary folders, compares binary road/path graphs, names, restriction sets, addresses, towns and scenery, and removes the temporary folders. It fails loudly if a difference is detected. No native performance or statewide conversion is guaranteed until tested on the target server.

## Railway simulation (initial integration)

Reconvert your existing `.osm.pbf` with the Java converter or rebuild the Rust converter before importing. New conversions include `rail-edges.bin` (48-byte big-endian track records) and `rail-points.tsv` (OSM station, halt, signal, switch and crossing nodes). Road-only worlds remain readable. Track speed limits, gauge, inferred elevation and electrification flags are retained. The Railway panel controls the train population, selects a service, follows trains in 3D or cab view, and switches between automatic operation and manual traction/braking. The server applies the same fixed-step clock to rail, road, pedestrian and bicycle traffic. Mapped crossings close ahead of trains and reopen after their tails pass. Cars and active travellers wait at closed crossings; a train brakes for detected road users on the crossing.

Services are currently generated bidirectional station shuttles, not actual GTFS timetables. Each service reserves its entire path and switch nodes for its lifetime, deliberately restricting throughput to avoid conflicting routes. Directional-only tracks are imported for display but excluded from shuttle routing. Route reservations are not a full German signal-box or PZB/LZB/ETCS implementation. Station stops and gradients are approximate; electrical flags are metadata, not traction-system enforcement. Rail-rail collision protection depends on shared OSM track nodes, and road-rail interaction depends on mapped crossings. No real-world safety use.

Test with `javac -cp bin -d bin tests/RailTest.java && java -cp bin RailTest /path/to/converted-world` (requires a converted extract with stations and level crossings, e.g. Vechta). Rust converter parity must be verified with `tests/check-rust.sh` on a machine with Cargo.

## Hybrid Java/Rust compute backend (VLC1)

The first hybrid release keeps Java authoritative for simulation, HTTP/SSE, map management and traffic rules. The separately launched Rust process handles shared reverse-Dijkstra route fields (including OSM turn restrictions) and multithreaded collision broadphase queries. Rust workers return candidates only; Java still resolves the actual collisions in the original deterministic order. Car AI, railway interlocking, pedestrian/cyclist routines and traffic-light state are still Java code. This is an incremental migration, not a fully native simulation engine.

```sh
./build.sh
./build-rust.sh             # builds converter AND compute worker
# OR ./build-compute.sh     # standalone worker; uses only rustc, no Cargo dependencies
./launch.sh --compute auto --compute-threads 8
```

Windows: `build.bat`, `powershell -File build-rust.ps1` (or `build-compute.ps1`), `launch.bat --compute auto --compute-threads 8`. `--compute auto` uses the native worker when installed; `--compute java` keeps all calculations in Java; `--compute rust` requires a successful native handshake at world load. Worker count accepts 1–64; default is available processors capped at 16. `--native-collision-min 1000` selects the minimum number of cars for offloading collision candidates. Set it to `0` to disable collision offload (routing remains native), or `1` for testing small populations. These defaults are provisional; socket overhead can outweigh native compute savings. Set `TRAFFIC_COMPUTE` on the server to override the installed worker path; it is not controlled by browser requests.

Java opens a temporary loopback-only TCP listener for each loaded world, starts `native/traffic-compute`, and authenticates a single persistent connection with a random one-time token. No extra publicly exposed port is required. World changes and shutdown close the old connection and terminate the child. The graph is transferred once, lazily on the first uncached route; this preserves the exact Java graph and existing TRJ1 files. Native pathfinding runs outside the simulation lock. Collision jobs use a persistent Rust thread pool; each batch reads immutable positions. If native routing is busy, the simulation uses Java broadphase without waiting for it. Socket failure, malformed replies, timeouts, worker termination and oversized collision batches fall back to Java without resetting vehicles. After a failed connection, reload the world to reconnect. The UI shows the active backend and completed native job counts; GET `/api/compute` also reports settings, counters and fallback details.

VLC1 protocol: network byte order; authentication `u32 magic=0x564c4331`, 32-byte token, echoed magic. Requests are serialized on one socket: opcode 1 uploads the graph and restrictions; opcode 2 requests a route field from Java-selected destination nodes; opcode 3 sends car positions and receives ordered candidate lists. Count fields and response indices are validated, and socket operations have deadlines. The native process maintains an additional graph copy, so hybrid routing trades memory for offload. No new map format or reconversion is needed.

### Verification

`./tests/check-compute.sh [path/to/converted-world]` compiles the standalone engine, runs its Rust unit tests, compares native and Java route fields and collision-candidate order, then kills the worker to test fallback. The optional world argument extends route parity checks to a real imported map. `TRAFFIC_COMPUTE="$PWD/tests/mock-compute.py"` may be used for Java-only protocol testing; this test double is not the native engine and must not be used for production. Existing Java rules, junction, jam-recovery, active-travel and railway regression tests remain applicable.

Actual Rust compilation and native performance are not verified in the original build environment (no Rust toolchain installed). Java integration and protocol tests with the test double passed. Full native/Java performance measurements on Niedersachsen are still needed before claiming a speed improvement.

### Adaptive traffic balancing

Enable **Adaptive traffic balancing (all AI cars)** under Fleet control. This fleet-wide toggle applies to current and future normal AI cars without changing their assigned destinations or city restrictions. The optional Java simulation mode uses a sparse per-directed-edge congestion index (stopped cars and wrecks have higher weights) plus the intended turns of nearby cars. It considers alternative legal exits at junctions, includes short connecting segments in congestion estimates, updates intended-route counts as cars divert, and uses a staggered ~10-second simulation-time cooldown to reduce route oscillation. Routed vehicles retain their destination and may choose only a bounded detour with a strictly decreasing remaining route cost; city-local vehicles stay within their selected area. Reckless and race vehicles are exempt.

Intersection grants also consider slow moving queues and short-term predicted exit clearance. Cars with a junction destination stop before its centre when possible. The regular signal, right-of-way, crossing, collision and recovery logic remains in place. No map reconversion or Rust rebuild is needed. The toggle is off by default and retained by a simulation reset (loading a new world restores the default). The UI reports cumulative reroutes and current cars reporting a blocked exit. This is local heuristic balancing, not globally optimal assignment or a guarantee against gridlock; existing jam recovery may still be useful.

Run `javac -encoding UTF-8 -cp bin -d testbin tests/*.java` then `java -cp bin:testbin AdaptiveTrafficTest` after `./build.sh` to exercise the new behaviour.

### Roundabout flow

Roundabout following uses directed-road distances across short OSM segments, rather than straight-line projection across adjacent lanes. Circulating cars use a 6 m clearance threshold and entering cars a 13 m threshold; overtaking is disabled near the ring. With adaptive balancing enabled, destination-routed entrants also check their planned exit for nearby stationary or slow queues before joining. The lookahead is bounded to 250 m of ring and 18 m of exit path. Normal priority, collision, signal and crossing rules remain in force. No map reconversion is required. This is a conservative local heuristic, not a guarantee of gridlock-free traffic. Run `java -cp bin:testbin RoundaboutFlowTest` after compiling the regression tests.

### Service roads and curved-road queues

Adaptive traffic balancing avoids selecting optional service/access roads as regional or city-local shortcuts when a legal, non-reversing regular-road alternative exists. Previously selected shortcut turns can be reconsidered before entry. Explicit destination routes and necessary access remain available. On adaptive single-direction lanes and two-way roads, following distance uses the directed route rather than a straight-line projection across bends; lookahead stops at immediate reversals. Existing priority and crossing rules are retained. Run `java -cp bin:testbin ServiceRoadFlowTest` for synthetic checks, or append the path to the imported Vechta world for the Visbeker Damm fixture. No map reconversion required.

### Deadlock override (pass-through zones)

Enable Adaptive traffic balancing in Fleet control, then enable **Deadlock override (pass-through zones)**. This optional, deliberately non-realistic simulation mode scans once per simulated second. After 60 simulated seconds of persistent stagnation it detects circular vehicle dependencies, blocked queue heads and physical overlaps, removes the affected AI vehicles and their dependent waiting followers, and releases stale reservations. Temporary red-light waits and protected railway/pedestrian waits are excluded. It supersedes ordinary one-car jam recovery while enabled. The desired population remains unchanged, so normal spawning can replenish the fleet; removed racers receive a separate deadlock DNF, not a crash.

The blockage is marked by a 35 m radius purple zone on the map/minimap, with elevation-aware matching. AI vehicles ignore marked junction signals and reservations, and cars in the same zone can pass through each other without impact damage or wreck penalties. Legal route connectivity, buildings, pedestrians, cyclists and railway crossing protection remain unchanged. The ignored-impact counter counts suppressed physics checks, not unique crashes. Incidents before marking are not retroactively erased. Clear pass-through zones, disable the override, disable adaptive balancing, or reset/change the world to discard the marks. Zones are session-local and not written into the map. This is a heuristic escape hatch and not a guarantee of zero deadlocks. Compile the regression tests and run `java -cp bin:testbin DeadlockOverrideTest`.

### Deadlock diagnostic exports

While Deadlock Override is enabled, the server records up to 90 simulated seconds of recent vehicle telemetry (sampled every 1–4 simulated seconds according to fleet size). Before marking zones or deleting a queue, it captures detector root classifications, recorded blocker/dependency links, all affected cars and bounded nearby context, last actual driving decisions and route scores, movement constraints, collision observations, directed road geometry, turn restrictions, signal phases and junction grants/reservations. These are deterministic decision records, not generated internal thoughts. The **Download latest report** and **Download all reports** controls in Fleet control export JSON via `/api/deadlocks/export?latest=1` or `/api/deadlocks/export`. Reports survive clearing zones, disabling the override, resets and changing worlds during the same server process. The archive is in memory (up to 12 reports and a soft 24-million-character budget); server restart clears it. Very large events may truncate history or nearby graph context, with limits recorded in the report. Recording does not alter vehicle decisions. Run `java -cp bin:testbin DeadlockReportTest` after compiling tests to check capture, retention and downloads.
