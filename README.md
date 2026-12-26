# Smart-City Traffic Operations Center (Hyderabad ITS)

A Spring Boot intelligent transportation system (ITS) simulation and operations dashboard for Greater Hyderabad, featuring Bureau of Public Roads (BPR) congestion cost modeling, dynamic route optimization, incident and weather injection, and emergency vehicle green-wave corridor preemption.

## Features

- **Live Hyderabad Metro Network**: Models 45 intersections and 83 road segments across Hyderabad (`src/main/resources/hyderabad-network.json`) with an interactive Leaflet map dashboard.
- **BPR Congestion & Route Optimization**: Computes recommended routes under live traffic density, weather conditions, active road incidents, and emergency corridor avoidance penalties.
- **Emergency Green-Wave Preemption**: Dispatches emergency vehicles (`AMBULANCE`, `FIRE_TRUCK`, `POLICE`, etc.) with priority signal preemption along active corridors and automatic re-evaluation on incident changes.
- **Simulation Engine**: Supports scheduled auto-ticks as well as manual step, pause, resume, reset, and city-wide traffic distribution controls.
- **Incident & Weather Controls**: Inject or clear road incidents, adjust segment traffic densities, and update weather conditions via REST API or the web UI.
- **Observability**: Spring Boot Actuator health, info, and metrics endpoints exposed under `/actuator`.

## Tech Stack

- **Java 25** & **Spring Boot 4.2.1** (Web MVC, Thymeleaf, Validation, Actuator)
- **Maven Wrapper** (`./mvnw` / `mvnw.cmd`)
- **Frontend**: Thymeleaf templates + vanilla JavaScript + bundled Leaflet (`src/main/resources/static/vendor/leaflet`)
- **Testing**: JUnit 5, Spring Boot Test, MockMvc

## Getting Started

### Prerequisites

- JDK 25 installed (or compatible with `java.version=25` in `pom.xml`)

### Run Locally

```bash
# Linux / macOS
./mvnw spring-boot:run

# Windows (PowerShell / CMD)
.\mvnw.cmd spring-boot:run
```

Then open [http://localhost:8080](http://localhost:8080) in your browser.

### Run Tests

```bash
# Linux / macOS
./mvnw test

# Windows
.\mvnw.cmd test
```

## Configuration

Simulation and cost-model defaults in `src/main/resources/application.properties`:

| Property | Default | Description |
| --- | --- | --- |
| `server.port` | `8080` | HTTP server port |
| `smartcity.simulation.auto-tick-enabled` | `true` | Enable scheduled background ticks |
| `smartcity.simulation.tick-interval-ms` | `5000` | Interval between automatic ticks (ms) |
| `smartcity.simulation.bpr-alpha` | `0.15` | BPR congestion model alpha factor |
| `smartcity.simulation.bpr-beta` | `4.0` | BPR congestion model beta exponent |
| `smartcity.simulation.emergency-congestion-relief` | `0.65` | Emergency vehicle congestion relief factor |
| `smartcity.simulation.civilian-corridor-avoidance-penalty` | `1.45` | Civilian avoidance penalty on active emergency corridors |

## REST API Overview

| Group | Method & Path | Description |
| --- | --- | --- |
| **Dashboard** | `GET /` | Interactive Traffic Operations Center web UI |
| **Network** | `GET /api/v1/network` | Full live city network snapshot & KPIs |
| | `GET /api/v1/roads` | All road segments with current state |
| | `GET /api/v1/signals` | All intersections and signal phases |
| | `GET /api/v1/events?limit=25` | Recent traffic & dispatch audit events (1–120) |
| **Routing** | `POST /api/v1/routes/recommend` | Compute optimal route recommendations |
| **Emergencies** | `GET /api/v1/emergencies` | List emergency dispatches |
| | `POST /api/v1/emergencies/dispatch` | Dispatch an emergency vehicle & activate preemption |
| | `POST /api/v1/emergencies/{dispatchId}/complete` | Mark an emergency dispatch completed |
| | `POST /api/v1/emergencies/{dispatchId}/cancel` | Cancel an emergency dispatch |
| **Conditions** | `PUT /api/v1/density` | Update traffic density on road segments |
| | `GET /api/v1/incidents` | List active road incidents |
| | `POST /api/v1/incidents` | Report a new road incident |
| | `DELETE /api/v1/incidents/{incidentId}` | Clear an active road incident |
| | `PUT /api/v1/weather` | Update simulated weather conditions |
| **Simulation** | `POST /api/v1/simulation/tick` | Advance simulation by one tick |
| | `POST /api/v1/simulation/pause` | Pause automatic simulation ticks |
| | `POST /api/v1/simulation/resume` | Resume automatic simulation ticks |
| | `POST /api/v1/simulation/reset` | Reset simulation to initial state |
| | `POST /api/v1/simulation/distribute` | Distribute simulated traffic across the city |
| **Actuator** | `GET /actuator/health` | Application health status |

## License

This project is licensed under the MIT License — see [LICENSE](LICENSE) for details.
