# GatlingExample (Gatling + Kotlin + InfluxDB + Grafana)

Небольшой проект для локального нагрузочного теста `GET https://jsonplaceholder.typicode.com/posts` с:

- HTML-отчётами Gatling по каждому прогону
- лайв-метриками: Gatling **Graphite plaintext writer** → **InfluxDB 1.8** (встроенный Graphite listener) → **Grafana** (InfluxQL), по той же схеме, что в [статье на Medium](https://medium.com/@george.scaria/performance-test-monitoring-with-gatling-grafana-and-influxdb-2dfb844f4ba8) и репозитории [performance-test-monitoring](https://github.com/georgescaria/performance-test-monitoring).

Важно про версию Gatling: **встроенный Graphite writer есть в Gatling 3.11.x**, а начиная примерно с **3.12+ он удалён из open-source ядра**. Поэтому в `build.gradle.kts` зафиксирован `gatlingVersion = "3.11.5"`.

## Предварительные требования

- Docker Desktop (или совместимый Docker Engine) и `docker compose` / `docker-compose`
- JDK 21+ (проект настроен на таргет JVM 21)

## Поднять InfluxDB + Grafana

```bash
docker compose up -d
```

Альтернатива (standalone CLI): `docker-compose up -d`.

Если порт **2003** занят старым стеком (graphite-exporter и т.п.):

```bash
docker rm -f gatling-graphite-exporter gatling-prometheus 2>/dev/null
docker compose up -d --remove-orphans
```

- Grafana: `http://localhost:3000` (логин/пароль `admin` / `admin`, анонимный viewer включён)
- InfluxDB HTTP (запросы, отладка): `http://localhost:8086` (учётные данные `admin` / `admin`, база `gatlingdb`)
- Graphite plaintext для Gatling: **`localhost:2003`** (приём в контейнере **InfluxDB**)

### Дашборды Grafana (папка Gatling)

Провиженятся из `grafana/dashboards/` (оригиналы из [performance-test-monitoring](https://github.com/georgescaria/performance-test-monitoring), плюс дашборды для сравнения прогонов):

- **Gatling Report Trend** — сравнение прогонов (таблица)
- **Gatling Report** — детальный вид, похожий на HTML-отчёт Gatling
- **Gatling** — live-графики (RPS, ошибки, перцентили)
- **Gatling Regression Overview** — baseline vs current: Δ p95/p99, error rate, per-request breakdown
- **Gatling Run History** — тренд p95/p99/error rate по всем прогонам
- **Gatling Run Overlay** — наложение двух прогонов (RPS, latency, KO/s)

**Workflow «до/после правки»:** после деплоя запустите тест → откройте **Gatling Run History** (тренд) → в **Gatling Regression Overview** выберите baseline = последний good run, current = свежий прогон → при необходимости **Gatling Run Overlay** для формы нагрузки.

Если после обновления репозитория остаётся старый дашборд **Gatling Overview (Prometheus)** (из прежнего стека), удалите его в UI или выполните:

```bash
curl -u admin:admin -X DELETE "http://localhost:3000/api/dashboards/uid/gatling-overview"
```

Либо сбросьте volume Grafana (удалит все локальные изменения в Grafana):

```bash
docker compose down
docker volume rm gatlingexample_grafana_data 2>/dev/null
docker compose up -d
```

После изменения JSON дашбордов в репозитории можно пересоздать контейнер Grafana:

```bash
docker compose up -d --force-recreate grafana
```

## Запуск smoke-теста Gatling

`gatling.conf` шлёт метрики на `localhost:2003` с префиксом по умолчанию `gatling`, так что **дополнительно ничего задавать не обязательно**, если compose поднят.

```bash
./gradlew gatlingRun --simulation org.example.PostsSimulation
```

Сменить base URL:

```bash
./gradlew gatlingRun --simulation org.example.PostsSimulation -DbaseUrl=https://jsonplaceholder.typicode.com
```

### Run ID и разделение прогонов в Grafana

Дашборды **Gatling Report** / **Gatling Report Trend** группируют данные по тегу Influx **`run`**. Он появляется только если путь Graphite попадает под шаблоны **`v2.gatling.*`** в [`influxdb.conf`](influxdb.conf).

При запуске через **`./gradlew gatlingRun`** в [`build.gradle.kts`](build.gradle.kts) автоматически задаётся уникальный префикс вида `v2.gatling.<UTC-время>[-<git-sha>].<region>.<users>` (регион и число пользователей можно переопределить: `-DloadRegion=eu` `-DloadUsers=10`; commit берётся из `git rev-parse`, `CI_COMMIT_SHORT_SHA` или `-DloadCommit=abc1234`). Тогда в таблице «Test Run Links» заполняется колонка **Run ID**, а прогоны не сливаются.

Чтобы задать префикс вручную (в т.ч. без v2), передай его Gradle:

```bash
./gradlew gatlingRun --simulation org.example.PostsSimulation \
  -Dgatling.data.graphite.rootPathPrefix=run_$(date +%Y%m%d_%H%M%S)
```

## Где лежат HTML-отчёты

Gatling сохраняет результаты каждого прогона в отдельную папку (timestamp в имени):

- `build/reports/gatling/**/index.html` (Gradle plugin)

## Если графики пустые

- Контейнер `gatling-influxdb` запущен, `localhost:2003` доступен с хоста.
- В Grafana выбери интервал времени, покрывающий прогон.
- Проверка данных в InfluxDB (пример):

```bash
curl -G "http://localhost:8086/query" \
  --data-urlencode "db=gatlingdb" \
  --data-urlencode "u=admin" \
  --data-urlencode "p=admin" \
  --data-urlencode "q=SHOW MEASUREMENTS"
```

## Конфигурация в репозитории

| Путь | Назначение |
|------|------------|
| [docker-compose.yml](docker-compose.yml) | `influxdb`, `grafana` |
| [influxdb.conf](influxdb.conf) | InfluxDB + `[[graphite]]` и шаблоны путей Gatling → measurement/tags |
| [grafana/provisioning/datasources/datasources.yml](grafana/provisioning/datasources/datasources.yml) | datasource InfluxDB (`gatlingdb`) |
| [grafana/provisioning/dashboards/dashboards.yml](grafana/provisioning/dashboards/dashboards.yml) | провиженинг папки дашбордов |
| [grafana/dashboards/gatling-report-trend2.json](grafana/dashboards/gatling-report-trend2.json) | дашборд Gatling Report Trend |
| [grafana/dashboards/grafana-report_rev3.json](grafana/dashboards/grafana-report_rev3.json) | дашборд Gatling Report |
| [grafana/dashboards/gatling-dashboard.json](grafana/dashboards/gatling-dashboard.json) | live-дашборд Gatling |
| [grafana/dashboards/gatling-regression-overview.json](grafana/dashboards/gatling-regression-overview.json) | baseline vs current (регрессии) |
| [grafana/dashboards/gatling-run-history.json](grafana/dashboards/gatling-run-history.json) | тренд прогонов |
| [grafana/dashboards/gatling-run-overlay.json](grafana/dashboards/gatling-run-overlay.json) | overlay двух прогонов |
