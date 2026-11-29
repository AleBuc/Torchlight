# Torchlight

A desktop tool to visualize Kafka topics content.

![Reading a topic](docs/images/reading.png)

## Features

- **Connection profiles**: save your clusters and connect without authentication, with SASL/PLAIN or
  SASL/SCRAM (over TLS or not), or with TLS only. Secrets are never written to disk: they are typed on each
  connection.
- **Topic list**: a sortable table of the topics, with their partitions and message counts, filtered as you type.
- **Reading**: each topic is read in its own tab, from its beginning, then continuously. Pause the reading to look
  at the messages, change the filters during the pause, and resume where you left off.
- **Decoding**: keys and values are decoded as String, JSON (pretty-printed), Integer, Long, Float or Double, as
  written by the Kafka serializers.
- **Filters**: show the messages from and until a given time: earliest, now, today, yesterday or a specific date, in
  your time zone. Switching the key or value type decodes the messages already read again.
- **Message detail**: metadata, key, value and headers (as text or hexadecimal) of the selected message, docked
  beside the list, with buttons to copy the key and the value.
- **Keyboard**: <kbd>Ctrl</kbd>+<kbd>F</kbd> to search a topic, <kbd>F5</kbd> to refresh the list,
  <kbd>Enter</kbd> to read the selected topic or to open the selected message, <kbd>Ctrl</kbd>+<kbd>P</kbd> to pause
  or resume the reading, <kbd>Esc</kbd> to close the detail or to cancel a connection.
- Light and dark themes, following the system.

| Login | Topics |
|---|---|
| ![Login](docs/images/login.png) | ![Topics](docs/images/topics.png) |

## Prerequisites

- JDK 25
- Maven 3.9 or later
- Docker, to start a local broker or to run the Kafka tests (optional)

## Run

```shell
mvn javafx:run
```

Profiles are saved in `~/.torchlight/login.json`, and logs are written to `~/.torchlight/logs`.

## Local Kafka cluster

`docker-compose.yml` starts a single-node broker on `localhost:9092`, with a Schema Registry on
`localhost:8081`:

```shell
docker compose up -d
```

The topics are kept in the `broker-data` volume. `docker compose down -v` removes them.

To produce a few messages to try Torchlight:

```shell
docker exec -i broker kafka-console-producer --bootstrap-server localhost:9092 --topic demo <<< 'Hello Torchlight'
```

## Build

```shell
mvn verify
```

runs the tests and measures their coverage: the report is written in `target/site/jacoco/index.html`.

- The Kafka reading and writing are tested against a broker started by Testcontainers: these tests are skipped when
  Docker is not available.
- The screens are driven by TestFX and rendered in memory by Monocle: the tests open no window and need no display.
  They save profiles and settings in `target/test-home`, never in your home directory.

### Self-contained application

```shell
mvn clean package -Ppackage
```

builds an application with its own Java runtime in `target/jpackage/dist/Torchlight`: run `bin/Torchlight`
(`Torchlight.exe` on Windows). It only runs on the platform it was built on.

### Executable jar

```shell
mvn clean package -Pexecutable-jar
```

builds `target/torchlight-<version>.jar`, a single jar for Linux (x64), Windows (x64) and macOS (Apple silicon).
It holds the application and its dependencies, but no Java runtime: with Java 25 or later installed, run

```shell
java -jar torchlight-<version>.jar
```

### Releases

Pushing a version tag, such as `v0.1.0`, publishes a GitHub release with the self-contained application for Linux
and Windows, and the executable jar. The tag must match the version of the `pom.xml`.

## License

[Apache License 2.0](LICENSE)
