let latestSnapshot = null;
let highlightedRoutes = []; // array of { roadIds: Set<string>, color: string, rank: number }
let selectedRouteIndex = 0;
let originPickNext = true;
let selectedAsset = null;

const ROUTE_COLORS = ['#c084fc', '#38bdf8', '#34d399', '#fbbf24', '#f472b6', '#fb7185', '#a3e635', '#818cf8'];

let map = null;
let baseTileLayer = null;
let roadsLayerGroup = null;
let routeLayerGroup = null;
let signalsLayerGroup = null;
let vehiclesLayerGroup = null;
let incidentsLayerGroup = null;
let didInitialFit = false;

const TILE_URLS = {
    DARK: {
        url: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
        attribution: '&copy; OpenStreetMap contributors',
        darkMode: true
    },
    OSM: {
        url: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
        attribution: '&copy; OpenStreetMap contributors',
        darkMode: false
    }
};

const WEATHER_INFO = {
    CLEAR: { icon: '\u2600', label: 'CLEAR \u00b7 100% GRIP', advisory: 'Clear sky, nominal road grip', tint: 'transparent' },
    RAIN: { icon: '\uD83C\uDF27', label: 'RAIN \u00b7 92% CAPACITY', advisory: 'Wet pavement, moderate speed reduction', tint: 'rgba(14,116,144,0.10)' },
    HEAVY_RAIN: { icon: '\u26C8', label: 'MONSOON / HEAVY RAIN \u00b7 78% CAP', advisory: 'Waterlogging & reduced visibility', tint: 'rgba(14,116,144,0.20)' },
    FOG: { icon: '\uD83C\uDF2B', label: 'DENSE FOG \u00b7 85% CAP', advisory: 'Low visibility caution', tint: 'rgba(148,163,184,0.18)' },
    SNOW: { icon: '\u2744', label: 'SNOW \u00b7 70% CAP', advisory: 'Accumulation reducing lane capacity', tint: 'rgba(186,230,253,0.16)' },
    ICE: { icon: '\uD83E\uDDCA', label: 'BLACK ICE \u00b7 55% CAP', advisory: 'Severe braking hazard', tint: 'rgba(125,211,252,0.20)' },
    STORM: { icon: '\u26A1', label: 'SEVERE STORM \u00b7 65% CAP', advisory: 'High winds & heavy precipitation', tint: 'rgba(30,58,138,0.24)' }
};

function updateClock() {
    const el = document.getElementById('opsClock');
    if (el) {
        el.textContent = new Date().toLocaleTimeString([], { hour12: false });
    }
}
setInterval(updateClock, 1000);
updateClock();

function initMapIfNeeded() {
    if (map || typeof L === 'undefined') return;
    const container = document.getElementById('hyderabadMap');
    if (!container) return;

    map = L.map('hyderabadMap', {
        center: [17.4065, 78.4691],
        zoom: 11,
        zoomControl: true
    });

    container.classList.add('dark-map-mode');
    baseTileLayer = L.tileLayer(TILE_URLS.DARK.url, {
        maxZoom: 18,
        attribution: TILE_URLS.DARK.attribution
    }).addTo(map);

    roadsLayerGroup = L.layerGroup().addTo(map);
    routeLayerGroup = L.layerGroup().addTo(map);
    incidentsLayerGroup = L.layerGroup().addTo(map);
    signalsLayerGroup = L.layerGroup().addTo(map);
    vehiclesLayerGroup = L.layerGroup().addTo(map);
}

function switchBasemap(mode) {
    if (!map || !TILE_URLS[mode]) return;
    const container = document.getElementById('hyderabadMap');
    if (container) {
        container.classList.toggle('dark-map-mode', Boolean(TILE_URLS[mode].darkMode));
    }
    if (baseTileLayer) map.removeLayer(baseTileLayer);
    baseTileLayer = L.tileLayer(TILE_URLS[mode].url, {
        maxZoom: 18,
        attribution: TILE_URLS[mode].attribution
    }).addTo(map);
}

function fitCityView() {
    if (!map || !latestSnapshot || latestSnapshot.intersections.length === 0) return;
    const bounds = L.latLngBounds(latestSnapshot.intersections.map(i => [i.lat, i.lng]));
    map.fitBounds(bounds, { padding: [26, 26] });
}

function switchTab(tabId, btn) {
    document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
    document.querySelectorAll('.tab-pane').forEach(p => p.classList.remove('active'));
    btn.classList.add('active');
    const target = document.getElementById(tabId);
    if (target) target.classList.add('active');
}

async function apiFetch(url, options = {}) {
    const config = {
        headers: { 'Content-Type': 'application/json' },
        ...options
    };
    const response = await fetch(url, config);
    if (response.status === 204) return null;
    const text = await response.text();
    const data = text ? JSON.parse(text) : null;
    if (!response.ok) {
        const msg = data?.message || data?.error || `Request failed (${response.status})`;
        throw new Error(msg);
    }
    return data;
}

function showToast(message, isError = false) {
    const toast = document.getElementById('toastBanner');
    if (!toast) return;
    toast.textContent = message;
    toast.className = isError ? 'toast error' : 'toast';
    clearTimeout(window.__toastTimer);
    window.__toastTimer = setTimeout(() => {
        toast.className = 'toast hidden';
    }, 3600);
}

async function refreshSnapshot() {
    try {
        initMapIfNeeded();
        const snapshot = await apiFetch('/api/v1/network');
        latestSnapshot = snapshot;
        populateSelectorsIfNeeded(snapshot);
        renderKpis(snapshot.kpis);
        renderMapHud(snapshot);
        renderHyderabadMap(snapshot);
        renderInspector();
        renderEmergencies(snapshot.emergencyDispatches);
        renderIncidents(snapshot.activeIncidents);
        renderTelemetryTable();
        renderEvents(snapshot.recentEvents);

        const syncEl = document.getElementById('syncStatus');
        if (syncEl) syncEl.textContent = `Last sync ${new Date().toLocaleTimeString([], { hour12: false })}`;
    } catch (err) {
        console.error('Failed to refresh network snapshot:', err);
        const syncEl = document.getElementById('syncStatus');
        if (syncEl) syncEl.textContent = `Sync error: ${err.message}`;
    }
}

function populateSelectorsIfNeeded(snapshot) {
    const routeOrigin = document.getElementById('routeOrigin');
    if (!routeOrigin) return;

    const badge = document.getElementById('networkMetaBadge');
    if (badge) {
        badge.textContent = `${snapshot.intersections.length} Junctions \u00b7 ${snapshot.roadSegments.length} Segments`;
    }

    if (routeOrigin.options.length === 0 && snapshot.intersections.length > 0) {
        const intOptions = snapshot.intersections
            .map(i => `<option value="${i.id}">${i.id} \u2014 ${escapeHtml(i.name)} (${i.zone})</option>`)
            .join('');
        ['routeOrigin', 'routeDestination', 'emgOrigin', 'emgDestination'].forEach(id => {
            const el = document.getElementById(id);
            if (el) el.innerHTML = intOptions;
        });
        document.getElementById('routeOrigin').value = 'HYD-CHM';
        document.getElementById('routeDestination').value = 'HYD-HTC';
        document.getElementById('emgOrigin').value = 'HYD-CHM';
        document.getElementById('emgDestination').value = 'HYD-JBL';
    }

    const incRoad = document.getElementById('incRoadId');
    if (incRoad && incRoad.options.length === 0 && snapshot.roadSegments.length > 0) {
        const roadOptions = snapshot.roadSegments
            .map(r => `<option value="${r.id}">${r.id}: ${escapeHtml(r.name)} (${r.fromIntersectionId}\u2192${r.toIntersectionId})</option>`)
            .join('');
        incRoad.innerHTML = roadOptions;
        document.getElementById('weatherRoadId').innerHTML = roadOptions;
        document.getElementById('densityRoadId').innerHTML =
            `<option value="">-- Use Selected Zone --</option>` + roadOptions;
        incRoad.value = 'R-PNJ-AMP-F';
        document.getElementById('densityRoadId').value = 'R-PNJ-AMP-F';
        document.getElementById('weatherRoadId').value = 'R-PNJ-AMP-F';
    }
}

function renderKpis(kpis) {
    const densityPct = Math.round(kpis.averageTrafficDensity * 100);
    document.getElementById('kpiTick').textContent = kpis.simulationTick;
    document.getElementById('kpiDensity').textContent = densityPct + '%';
    const bar = document.getElementById('kpiDensityBar');
    if (bar) bar.style.width = Math.min(100, densityPct) + '%';

    document.getElementById('kpiCongested').textContent = kpis.congestedSegmentsCount;
    const totalRoadsEl = document.getElementById('kpiTotalRoads');
    if (totalRoadsEl) totalRoadsEl.textContent = kpis.totalRoadSegments;
    const utilEl = document.getElementById('kpiUtilization');
    if (utilEl) utilEl.textContent = (kpis.routeUtilizationPercent ?? 0) + '%';
    const utilCountEl = document.getElementById('kpiUtilizedCount');
    if (utilCountEl) utilCountEl.textContent = kpis.utilizedSegmentsCount ?? 0;
    document.getElementById('kpiClosed').textContent = kpis.closedSegmentsCount;
    document.getElementById('kpiIncidents').textContent = kpis.activeIncidentsCount;
    document.getElementById('kpiEmergencies').textContent = kpis.activeEmergencyDispatchesCount;
    document.getElementById('kpiPreempted').textContent = kpis.preemptedSignalsCount;

    const w = kpis.dominantWeather || 'CLEAR';
    const wMeta = WEATHER_INFO[w] || WEATHER_INFO.CLEAR;
    document.getElementById('kpiWeather').textContent = w;
    const advEl = document.getElementById('kpiWeatherAdvisory');
    if (advEl) advEl.textContent = wMeta.advisory;

    const badge = document.getElementById('simStatusBadge');
    const toggleBtn = document.getElementById('toggleSimBtn');
    if (kpis.autoSimulationRunning) {
        badge.textContent = 'AUTO-TICK ON';
        badge.className = 'status-pill status-running';
        toggleBtn.textContent = 'Pause';
    } else {
        badge.textContent = 'PAUSED';
        badge.className = 'status-pill status-paused';
        toggleBtn.textContent = 'Resume';
    }
}

function renderMapHud(snapshot) {
    const w = snapshot.kpis.dominantWeather || 'CLEAR';
    const wMeta = WEATHER_INFO[w] || WEATHER_INFO.CLEAR;
    const weatherPill = document.getElementById('hudWeatherPill');
    if (weatherPill) {
        weatherPill.textContent = `${wMeta.icon} ${wMeta.label}`;
    }

    const tintEl = document.getElementById('weatherTintOverlay');
    if (tintEl) {
        tintEl.style.background = wMeta.tint;
    }

    const activeCount = snapshot.kpis.activeEmergencyDispatchesCount;
    const preemptedCount = snapshot.kpis.preemptedSignalsCount;
    const preemptPill = document.getElementById('hudPreemptionPill');
    if (preemptPill) {
        if (activeCount > 0) {
            preemptPill.textContent = `\uD83D\uDEA8 GREEN-WAVE ACTIVE \u00b7 ${activeCount} UNIT(S) \u00b7 ${preemptedCount} SIGNAL(S)`;
            preemptPill.classList.add('active-alert');
        } else {
            preemptPill.textContent = 'GREEN-WAVE: STANDBY';
            preemptPill.classList.remove('active-alert');
        }
    }
}

function densityColor(road) {
    if (road.fullyClosed) return '#ef4444';
    if (road.preempted) return '#22d3ee';
    if (road.trafficDensity >= 0.78) return '#ef4444';
    if (road.trafficDensity >= 0.52) return '#f59e0b';
    return '#10b981';
}

function offsetLatLngPath(coords, offsetDeg) {
    if (!coords || coords.length < 2) return coords || [];
    const shifted = [];
    for (let i = 0; i < coords.length; i++) {
        const prev = coords[Math.max(0, i - 1)];
        const next = coords[Math.min(coords.length - 1, i + 1)];
        const dLat = next[0] - prev[0];
        const dLng = next[1] - prev[1];
        const len = Math.hypot(dLat, dLng) || 1;
        // Perpendicular vector to segment direction
        const nLat = -dLng / len;
        const nLng = dLat / len;
        shifted.push([coords[i][0] + nLat * offsetDeg, coords[i][1] + nLng * offsetDeg]);
    }
    return shifted;
}

function renderHyderabadMap(snapshot) {
    if (!map || !roadsLayerGroup) return;

    roadsLayerGroup.clearLayers();
    routeLayerGroup.clearLayers();
    incidentsLayerGroup.clearLayers();
    signalsLayerGroup.clearLayers();
    vehiclesLayerGroup.clearLayers();

    const byId = new Map(snapshot.intersections.map(i => [i.id, i]));

    if (!didInitialFit && snapshot.intersections.length > 0) {
        didInitialFit = true;
        fitCityView();
    }

    for (const road of snapshot.roadSegments) {
        const from = byId.get(road.fromIntersectionId);
        const to = byId.get(road.toIntersectionId);
        if (!from || !to) continue;

        const baseCoords = (road.pathCoordinates && road.pathCoordinates.length >= 2)
            ? road.pathCoordinates
            : [[from.lat, from.lng], [to.lat, to.lng]];

        const coords = offsetLatLngPath(baseCoords, 0.00055);
        const color = densityColor(road);
        const isSelected = selectedAsset?.kind === 'road' && selectedAsset.id === road.id;
        const weight = road.preempted ? 5.5 : (isSelected ? 6 : (road.roadType === 'HIGHWAY' ? 4.5 : (road.utilized ? 3.6 : 2.4)));
        const opacity = road.fullyClosed ? 0.78 : (road.utilized ? 0.90 : 0.48);

        const line = L.polyline(coords, {
            color,
            weight,
            opacity,
            dashArray: road.fullyClosed ? '7 6' : null
        });

        line.bindTooltip(
            `<strong>${escapeHtml(road.name)}</strong> (${road.id})<br>`
            + `Load: ${Math.round(road.trafficDensity * 100)}% \u00b7 Lanes: ${road.availableLanes}/${road.lanes} \u00b7 ${road.utilized ? 'ACTIVE CORRIDOR' : 'IDLE'}<br>`
            + `Distance: ${(road.distanceMeters / 1000).toFixed(2)} km \u00b7 Weather: ${road.weatherCondition}`
            + (road.preempted ? `<br><span style="color:#22d3ee">PREEMPTED by ${road.preemptedByDispatchId}</span>` : ''),
            { sticky: true }
        );
        line.on('click', () => selectRoad(road.id));
        line.addTo(roadsLayerGroup);

        if (highlightedRoutes.length > 0) {
            const showAll = document.getElementById('showAllRoutes')?.checked !== false;
            highlightedRoutes.forEach((hr, idx) => {
                if (!showAll && idx !== selectedRouteIndex) return;
                if (hr.roadIds.has(road.id)) {
                    const isPrimary = idx === selectedRouteIndex;
                    L.polyline(coords, {
                        color: hr.color,
                        weight: isPrimary ? 7 : 4.5,
                        opacity: isPrimary ? 0.94 : 0.72,
                        dashArray: isPrimary ? null : '8 6'
                    }).addTo(routeLayerGroup);
                }
            });
        }

        if (road.activeIncidents && road.activeIncidents.length > 0) {
            const mid = coords[Math.floor(coords.length / 2)];
            const incIcon = L.divIcon({
                className: '',
                html: `<div class="inc-pin ${road.fullyClosed ? 'closed' : ''}">${road.fullyClosed ? '\u2715' : '!'}</div>`,
                iconSize: [18, 18],
                iconAnchor: [9, 9]
            });
            L.marker(mid, { icon: incIcon })
                .bindTooltip(`${escapeHtml(road.activeIncidents[0].description)} (${road.activeIncidents[0].severity})`)
                .on('click', () => selectRoad(road.id))
                .addTo(incidentsLayerGroup);
        }
    }

    for (const node of snapshot.intersections) {
        let dotClass = 'normal';
        if (node.signalPhase === 'EMERGENCY_GREEN_WAVE') dotClass = 'preempt';
        else if (node.signalPhase === 'ADAPTIVE_CONGESTION_RELIEF') dotClass = 'adaptive';
        else if (node.signalPhase === 'ALL_RED_SAFETY_HOLD') dotClass = 'hold';

        const shortCode = node.id.replace('HYD-', '');
        const icon = L.divIcon({
            className: '',
            html: `<div class="signal-marker-wrap">
                       <div class="signal-dot ${dotClass}"></div>
                       <div class="signal-label">${escapeHtml(shortCode)}</div>
                   </div>`,
            iconSize: [44, 30],
            iconAnchor: [22, 9]
        });

        L.marker([node.lat, node.lng], { icon })
            .bindTooltip(
                `<strong>${escapeHtml(node.name)}</strong> (${node.id})<br>`
                + `Zone: ${node.zone} \u00b7 Signal: ${node.signalPhase}`
                + (node.preemptedByDispatchId ? `<br><span style="color:#22d3ee">Preempted by ${node.preemptedByDispatchId}</span>` : ''),
                { direction: 'top', offset: [0, -8] }
            )
            .on('click', () => selectIntersection(node.id))
            .addTo(signalsLayerGroup);
    }

    const activeDispatches = snapshot.emergencyDispatches.filter(d => d.active);
    activeDispatches.forEach((d, idx) => {
        const pos = byId.get(d.currentIntersectionId);
        if (!pos) return;
        const iconChar = d.vehicleType === 'FIRE_TRUCK' ? '\uD83D\uDE92'
            : (d.vehicleType === 'POLICE' ? '\uD83D\uDE93'
                : (d.vehicleType === 'HAZMAT_RESPONSE' ? '\u2623' : '\uD83D\uDE91'));

        const vehIcon = L.divIcon({
            className: '',
            html: `<div class="emg-pin">${iconChar} ${escapeHtml(d.vehicleId)}</div>`,
            iconSize: [90, 22],
            iconAnchor: [45, 28 + (idx % 2) * 20]
        });

        L.marker([pos.lat, pos.lng], { icon: vehIcon, interactive: false })
            .addTo(vehiclesLayerGroup);
    });
}

function selectIntersection(id) {
    selectedAsset = { kind: 'intersection', id };
    if (originPickNext) {
        document.getElementById('routeOrigin').value = id;
        document.getElementById('emgOrigin').value = id;
    } else {
        document.getElementById('routeDestination').value = id;
        document.getElementById('emgDestination').value = id;
    }
    originPickNext = !originPickNext;
    renderInspector();
}

function selectRoad(roadId) {
    selectedAsset = { kind: 'road', id: roadId };
    if (latestSnapshot) {
        const road = latestSnapshot.roadSegments.find(r => r.id === roadId);
        if (road) {
            document.getElementById('incRoadId').value = roadId;
            document.getElementById('densityRoadId').value = roadId;
            document.getElementById('weatherRoadId').value = roadId;
            document.getElementById('densityValue').value = road.trafficDensity.toFixed(2);
            document.getElementById('densityValLabel').textContent = road.trafficDensity.toFixed(2);
        }
    }
    renderInspector();
    if (latestSnapshot) renderHyderabadMap(latestSnapshot);
}

function renderInspector() {
    const container = document.getElementById('assetInspector');
    if (!container || !latestSnapshot || !selectedAsset) return;

    if (selectedAsset.kind === 'intersection') {
        const node = latestSnapshot.intersections.find(i => i.id === selectedAsset.id);
        if (!node) return;
        container.innerHTML = `
            <div class="card-top">
                <strong>Hyderabad Junction: ${escapeHtml(node.name)} (${node.id})</strong>
                <span class="badge ${node.preempted ? 'badge-cyan' : ''}">${node.signalPhase}</span>
            </div>
            <div class="inspector-grid">
                <div class="inspector-stat"><span>Zone</span><strong>${node.zone}</strong></div>
                <div class="inspector-stat"><span>Coordinates</span><strong>${node.lat.toFixed(4)}, ${node.lng.toFixed(4)}</strong></div>
                <div class="inspector-stat"><span>Avg Signal Delay</span><strong>${node.intersectionDelaySeconds}s</strong></div>
                <div class="inspector-stat"><span>Preempt Owner</span><strong>${node.preemptedByDispatchId || 'None'}</strong></div>
            </div>`;
    } else if (selectedAsset.kind === 'road') {
        const road = latestSnapshot.roadSegments.find(r => r.id === selectedAsset.id);
        if (!road) return;
        const loadPct = Math.round(road.trafficDensity * 100);
        const estSpeed = Math.max(8, Math.round(road.baseSpeedKmh / (1 + 0.15 * Math.pow(road.trafficDensity, 4))));
        container.innerHTML = `
            <div class="card-top">
                <strong>Corridor: ${escapeHtml(road.name)} (${road.id})</strong>
                <span class="badge ${road.preempted ? 'badge-cyan' : ''}">${road.fromIntersectionId} \u2192 ${road.toIntersectionId} \u00b7 ${road.roadType}</span>
            </div>
            <div class="inspector-grid">
                <div class="inspector-stat"><span>Traffic Load</span><strong>${loadPct}% V/C</strong></div>
                <div class="inspector-stat"><span>Est. Speed</span><strong>${road.fullyClosed ? '0 km/h (CLOSED)' : estSpeed + ' / ' + road.baseSpeedKmh + ' km/h'}</strong></div>
                <div class="inspector-stat"><span>Length</span><strong>${(road.distanceMeters / 1000).toFixed(2)} km</strong></div>
                <div class="inspector-stat"><span>Lanes Open</span><strong>${road.availableLanes} / ${road.lanes}</strong></div>
                <div class="inspector-stat"><span>Weather</span><strong>${road.weatherCondition}</strong></div>
            </div>`;
    }
}

function renderTelemetryTable() {
    const tbody = document.getElementById('telemetryTableBody');
    if (!tbody || !latestSnapshot) return;

    const query = (document.getElementById('roadFilterInput')?.value || '').trim().toLowerCase();
    const statusFilter = document.getElementById('roadFilterStatus')?.value || 'ALL';

    const rows = latestSnapshot.roadSegments
        .filter(r => {
            if (query && !r.id.toLowerCase().includes(query)
                && !r.name.toLowerCase().includes(query)
                && !r.fromIntersectionId.toLowerCase().includes(query)
                && !r.toIntersectionId.toLowerCase().includes(query)) {
                return false;
            }
            if (statusFilter === 'CONGESTED') return r.trafficDensity >= 0.65;
            if (statusFilter === 'INCIDENTS') return r.activeIncidents.length > 0 || r.fullyClosed;
            if (statusFilter === 'PREEMPTED') return r.preempted;
            return true;
        })
        .sort((a, b) => (b.fullyClosed - a.fullyClosed)
            || (b.activeIncidents.length - a.activeIncidents.length)
            || (b.trafficDensity - a.trafficDensity));

    tbody.innerHTML = rows.slice(0, 25).map(r => {
        const pct = Math.min(100, Math.round(r.trafficDensity * 100));
        const color = densityColor(r);
        let stateLabel = r.utilized ? 'UTILIZED' : 'IDLE';
        if (r.fullyClosed) stateLabel = 'CLOSED';
        else if (r.preempted) stateLabel = `PREEMPT (${r.preemptedByDispatchId})`;
        else if (r.activeIncidents.length > 0) stateLabel = `INCIDENT (${r.activeIncidents.length})`;
        else if (r.trafficDensity >= 0.78) stateLabel = 'CONGESTED';

        return `
            <tr onclick="selectRoad('${r.id}')">
                <td><strong>${escapeHtml(r.name)}</strong><br><span class="muted">${r.id}</span></td>
                <td>${r.fromIntersectionId} \u2192 ${r.toIntersectionId}</td>
                <td>${r.roadType}</td>
                <td>
                    <span class="mini-load-bar"><span class="mini-load-fill" style="width:${pct}%;background:${color}"></span></span>
                    ${Math.round(r.trafficDensity * 100)}%
                </td>
                <td>${r.availableLanes}/${r.lanes}</td>
                <td>${r.weatherCondition}</td>
                <td><span class="badge ${r.preempted ? 'badge-cyan' : ''}">${stateLabel}</span></td>
            </tr>`;
    }).join('');
}

async function runScenario(name) {
    try {
        await apiFetch('/api/v1/simulation/reset', { method: 'POST' });

        if (name === 'IT_SURGE') {
            await apiFetch('/api/v1/density', {
                method: 'PUT',
                body: JSON.stringify({ zone: 'IT_CORRIDOR', trafficDensity: 1.05 })
            });
            await apiFetch('/api/v1/density', {
                method: 'PUT',
                body: JSON.stringify({ zone: 'CENTRAL', trafficDensity: 0.90 })
            });
            showToast('Hyderabad IT Corridor & Central Peak Surge active');
        } else if (name === 'CHARMINAR_JUBILEE') {
            await apiFetch('/api/v1/incidents', {
                method: 'POST',
                body: JSON.stringify({
                    roadId: 'R-KHB-PNJ-F',
                    type: 'ACCIDENT',
                    severity: 'CRITICAL',
                    blockedLanes: 3,
                    fullClosure: true,
                    durationTicks: 14,
                    description: 'Major collision blocking Raj Bhavan - Panjagutta'
                })
            });
            await apiFetch('/api/v1/emergencies/dispatch', {
                method: 'POST',
                body: JSON.stringify({
                    vehicleId: '108-AMB-01',
                    vehicleType: 'AMBULANCE',
                    priority: 'CRITICAL_LIFE_THREAT',
                    originIntersectionId: 'HYD-CHM',
                    destinationIntersectionId: 'HYD-JBL',
                    notes: 'Code-3 trauma Charminar to Apollo Jubilee Hills'
                })
            });
            showToast('108 Ambulance dispatched Charminar \u2192 Jubilee Hills bypassing Panjagutta closure');
        } else if (name === 'MONSOON_PVNR') {
            await apiFetch('/api/v1/weather', {
                method: 'PUT',
                body: JSON.stringify({ weatherCondition: 'HEAVY_RAIN' })
            });
            await apiFetch('/api/v1/incidents', {
                method: 'POST',
                body: JSON.stringify({
                    roadId: 'R-MDH-ATB-F',
                    type: 'FLOODING',
                    severity: 'HIGH',
                    blockedLanes: 3,
                    fullClosure: true,
                    durationTicks: 12,
                    description: 'Monsoon waterlogging on PVNR Expressway ramp'
                })
            });
            await apiFetch('/api/v1/emergencies/dispatch', {
                method: 'POST',
                body: JSON.stringify({
                    vehicleId: 'RGIA-FIRE-04',
                    vehicleType: 'FIRE_TRUCK',
                    priority: 'HIGH',
                    originIntersectionId: 'HYD-NAM',
                    destinationIntersectionId: 'HYD-SHM',
                    notes: 'Airport emergency rerouted via Outer Ring Road'
                })
            });
            showToast('Monsoon flooding on PVNR Expy: Airport fire unit routed via alternate corridor');
        } else if (name === 'PANJAGUTTA_CONFLICT') {
            await apiFetch('/api/v1/emergencies/dispatch', {
                method: 'POST',
                body: JSON.stringify({
                    vehicleId: 'HYD-POL-14',
                    vehicleType: 'POLICE',
                    priority: 'MEDIUM',
                    originIntersectionId: 'HYD-KHB',
                    destinationIntersectionId: 'HYD-PNJ',
                    notes: 'VIP traffic escort'
                })
            });
            await apiFetch('/api/v1/emergencies/dispatch', {
                method: 'POST',
                body: JSON.stringify({
                    vehicleId: '108-AMB-99',
                    vehicleType: 'AMBULANCE',
                    priority: 'CRITICAL_LIFE_THREAT',
                    originIntersectionId: 'HYD-AMP',
                    destinationIntersectionId: 'HYD-PNJ',
                    notes: 'Critical cardiac override at Panjagutta'
                })
            });
            showToast('Critical 108 Ambulance preempted Police escort at Panjagutta Cross');
        }

        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function submitRouteRequest(event) {
    event.preventDefault();
    const payload = {
        originIntersectionId: document.getElementById('routeOrigin').value,
        destinationIntersectionId: document.getElementById('routeDestination').value,
        vehicleClass: document.getElementById('routeVehicleClass').value,
        maxAlternatives: Number(document.getElementById('routeAlternatives').value),
        avoidHighways: document.getElementById('routeAvoidHighways').checked
    };

    try {
        const res = await apiFetch('/api/v1/routes/recommend', {
            method: 'POST',
            body: JSON.stringify(payload)
        });
        renderRouteResults(res);
        showToast(`Computed ${res.routes.length} Hyderabad route(s) for ${res.vehicleClass}`);
    } catch (err) {
        showToast(err.message, true);
    }
}

function redrawRouteOverlay() {
    if (latestSnapshot) renderHyderabadMap(latestSnapshot);
}

async function distributeCityTraffic() {
    try {
        await apiFetch('/api/v1/simulation/distribute', { method: 'POST' });
        showToast('City fleet distributed across all Hyderabad arterial & ORR corridors');
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

function renderRouteResults(res) {
    const container = document.getElementById('routeResults');
    if (!res.routes || res.routes.length === 0) {
        highlightedRoutes = [];
        container.innerHTML = '<p class="muted">No traversable routes found.</p>';
        if (latestSnapshot) renderHyderabadMap(latestSnapshot);
        return;
    }

    selectedRouteIndex = 0;
    highlightedRoutes = res.routes.map((r, idx) => ({
        rank: r.rank,
        roadIds: new Set(r.roadIds),
        color: ROUTE_COLORS[idx % ROUTE_COLORS.length]
    }));
    if (latestSnapshot) renderHyderabadMap(latestSnapshot);

    window.__lastRoutes = res.routes;
    container.innerHTML = res.routes.map((route, idx) => {
        const color = ROUTE_COLORS[idx % ROUTE_COLORS.length];
        return `
        <div class="card-item clickable ${idx === 0 ? 'active-route' : ''}" onclick="highlightRoute(${idx}, this)">
            <div class="card-top">
                <strong><span style="display:inline-block;width:10px;height:10px;border-radius:50%;background:${color};margin-right:6px;"></span>#${route.rank} ${escapeHtml(route.routeLabel)}</strong>
                <span class="badge">${Math.round(route.estimatedTravelSeconds / 60 * 10) / 10} min (${route.estimatedTravelSeconds}s)</span>
            </div>
            <div>Path: <code>${route.intersectionIds.join(' \u2192 ')}</code></div>
            <div class="card-meta">
                <span>Dist: ${(route.totalDistanceMeters / 1000).toFixed(2)} km</span>
                <span>Delay: +${route.delaySeconds}s</span>
                <span>Load: ${Math.round(route.averageDensity * 100)}%</span>
                <span>Incidents: ${route.incidentCountOnRoute}</span>
            </div>
            ${route.steps && route.steps.length > 0 ? `
                <div class="steps-list">
                    ${route.steps.map(s => `
                        <div class="step-row">
                            <span>${escapeHtml(s.roadName)} (${(s.distanceMeters / 1000).toFixed(1)} km)</span>
                            <span>${s.estimatedSeconds}s \u00b7 ${Math.round(s.trafficDensity * 100)}%${s.emergencyPreempted ? ' \u00b7 \u26A1PREEMPT' : ''}</span>
                        </div>`).join('')}
                </div>` : ''}
            ${route.warnings.length > 0 ? `<div class="warning-line">\u26A0 ${route.warnings.map(escapeHtml).join(' \u2022 ')}</div>` : ''}
        </div>
    `;
    }).join('');
}

function highlightRoute(idx, el) {
    if (!window.__lastRoutes || !window.__lastRoutes[idx]) return;
    selectedRouteIndex = idx;
    document.querySelectorAll('#routeResults .card-item').forEach(c => c.classList.remove('active-route'));
    el.classList.add('active-route');
    if (latestSnapshot) renderHyderabadMap(latestSnapshot);
}

async function submitEmergencyDispatch(event) {
    event.preventDefault();
    const payload = {
        vehicleId: document.getElementById('emgVehicleId').value.trim(),
        vehicleType: document.getElementById('emgType').value,
        priority: document.getElementById('emgPriority').value,
        originIntersectionId: document.getElementById('emgOrigin').value,
        destinationIntersectionId: document.getElementById('emgDestination').value,
        notes: document.getElementById('emgNotes').value.trim()
    };

    try {
        const dispatch = await apiFetch('/api/v1/emergencies/dispatch', {
            method: 'POST',
            body: JSON.stringify(payload)
        });
        showToast(`Dispatched ${dispatch.vehicleId} (${dispatch.dispatchId}) \u2014 ${dispatch.preemptedSignalCount} signal(s) preempted`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function completeDispatch(dispatchId) {
    try {
        await apiFetch(`/api/v1/emergencies/${encodeURIComponent(dispatchId)}/complete`, { method: 'POST' });
        showToast(`Dispatch ${dispatchId} marked ARRIVED`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function cancelDispatch(dispatchId) {
    try {
        await apiFetch(`/api/v1/emergencies/${encodeURIComponent(dispatchId)}/cancel`, { method: 'POST' });
        showToast(`Dispatch ${dispatchId} cancelled`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

function renderEmergencies(dispatches) {
    const container = document.getElementById('emergencyList');
    if (!container) return;
    if (!dispatches || dispatches.length === 0) {
        container.innerHTML = '<p class="muted">No emergency dispatches active. Submit a dispatch or launch a Hyderabad Scenario above.</p>';
        return;
    }

    container.innerHTML = dispatches.map(d => `
        <div class="card-item">
            <div class="card-top">
                <strong>${escapeHtml(d.vehicleId)} (${d.dispatchId}) \u00b7 ${d.vehicleType}</strong>
                <span class="badge ${d.active ? 'badge-cyan' : ''}">${d.status}</span>
            </div>
            <div>Priority: <strong>${d.priority}</strong> | At: <strong>${d.currentIntersectionId}</strong> \u2192 <strong>${d.destinationIntersectionId}</strong></div>
            <div>Corridor: <code>${(d.assignedIntersectionIds || []).join(' \u2192 ')}</code></div>
            <div class="card-meta">
                <span>ETA: ${d.estimatedArrivalSeconds}s</span>
                <span>Saved: ${d.timeSavedSeconds}s</span>
                <span>Signals: ${d.preemptedSignalCount}</span>
                <span>Reroutes: ${d.rerouteCount}</span>
            </div>
            ${d.active ? `
                <div style="display:flex; gap:6px; margin-top:4px;">
                    <button type="button" class="btn btn-xs btn-success" onclick="completeDispatch('${d.dispatchId}')">Complete Arrival</button>
                    <button type="button" class="btn btn-xs btn-danger" onclick="cancelDispatch('${d.dispatchId}')">Cancel</button>
                </div>` : ''}
        </div>
    `).join('');
}

async function submitIncident(event) {
    event.preventDefault();
    const payload = {
        roadId: document.getElementById('incRoadId').value,
        type: document.getElementById('incType').value,
        severity: document.getElementById('incSeverity').value,
        blockedLanes: Number(document.getElementById('incBlockedLanes').value),
        durationTicks: Number(document.getElementById('incDuration').value),
        fullClosure: document.getElementById('incFullClosure').checked
    };

    try {
        const inc = await apiFetch('/api/v1/incidents', {
            method: 'POST',
            body: JSON.stringify(payload)
        });
        showToast(`Reported ${inc.id} on ${inc.roadId}`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function clearIncident(incidentId) {
    try {
        await apiFetch(`/api/v1/incidents/${encodeURIComponent(incidentId)}`, { method: 'DELETE' });
        showToast(`Cleared incident ${incidentId}`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

function renderIncidents(incidents) {
    const container = document.getElementById('incidentList');
    if (!container) return;
    if (!incidents || incidents.length === 0) {
        container.innerHTML = '<p class="muted">No active incidents reported.</p>';
        return;
    }

    container.innerHTML = incidents.map(i => `
        <div class="card-item">
            <div class="card-top">
                <strong>${i.id} \u00b7 ${escapeHtml(i.description)}</strong>
                <button type="button" class="btn btn-xs btn-secondary" onclick="clearIncident('${i.id}')">Clear</button>
            </div>
            <div class="card-meta">
                <span>Road: ${i.roadId}</span>
                <span>Severity: ${i.severity}</span>
                <span>${i.fullClosure ? 'FULL CLOSURE' : i.blockedLanes + ' lane(s) blocked'}</span>
                <span>${i.remainingTicks} ticks left</span>
            </div>
        </div>
    `).join('');
}

async function submitDensity(event) {
    event.preventDefault();
    const roadId = document.getElementById('densityRoadId').value;
    const zone = document.getElementById('densityZone').value;
    const payload = {
        roadId: roadId || null,
        zone: roadId ? null : (zone || null),
        trafficDensity: Number(document.getElementById('densityValue').value)
    };

    try {
        const updated = await apiFetch('/api/v1/density', {
            method: 'PUT',
            body: JSON.stringify(payload)
        });
        showToast(`Updated traffic density on ${updated.length} road segment(s)`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function submitWeather(event) {
    event.preventDefault();
    const scope = document.getElementById('weatherScope').value;
    const condition = document.getElementById('weatherCondition').value;
    const payload = {
        weatherCondition: condition,
        zone: scope.startsWith('ZONE:') ? scope.slice(5) : null,
        roadId: scope === 'ROAD' ? document.getElementById('weatherRoadId').value : null
    };

    try {
        const updated = await apiFetch('/api/v1/weather', {
            method: 'PUT',
            body: JSON.stringify(payload)
        });
        showToast(`Weather updated to ${condition} on ${updated.length} road segment(s)`);
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function stepSimulation() {
    try {
        await apiFetch('/api/v1/simulation/tick', { method: 'POST' });
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function toggleSimulation() {
    const running = latestSnapshot?.kpis?.autoSimulationRunning;
    try {
        await apiFetch(running ? '/api/v1/simulation/pause' : '/api/v1/simulation/resume', { method: 'POST' });
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

async function resetSimulation() {
    try {
        highlightedRoutes = [];
        selectedRouteIndex = 0;
        selectedAsset = null;
        document.getElementById('assetInspector').innerHTML =
            '<div class="inspector-empty">Click any Hyderabad junction or road segment on the map to inspect real-time speed, V/C load, signal phase, and pre-fill route/dispatch controls.</div>';
        document.getElementById('routeResults').innerHTML =
            '<p class="muted">Network reset. Choose origin &amp; destination across Hyderabad to compute routes.</p>';
        await apiFetch('/api/v1/simulation/reset', { method: 'POST' });
        showToast('Hyderabad road network reset to baseline');
        await refreshSnapshot();
    } catch (err) {
        showToast(err.message, true);
    }
}

function renderEvents(events) {
    const feed = document.getElementById('eventFeed');
    if (!feed) return;
    if (!events || events.length === 0) {
        feed.innerHTML = '<p class="muted">No events recorded yet.</p>';
        return;
    }
    feed.innerHTML = events.slice(0, 30).map(ev => {
        const timeStr = new Date(ev.timestamp).toLocaleTimeString([], { hour12: false });
        let cls = '';
        if (ev.type.startsWith('EMERGENCY') || ev.type.startsWith('CORRIDOR')) cls = 'ev-emergency';
        else if (ev.type.startsWith('INCIDENT')) cls = 'ev-incident';
        else if (ev.type.startsWith('WEATHER') || ev.type.startsWith('DENSITY')) cls = 'ev-weather';

        return `
            <div class="event-row ${cls}">
                <span class="event-time">${timeStr}</span>
                <span class="event-type">${ev.type}</span>
                <span><strong>${escapeHtml(ev.subjectId)}</strong> \u2014 ${escapeHtml(ev.message)}</span>
            </div>`;
    }).join('');
}

function escapeHtml(str) {
    if (str == null) return '';
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

refreshSnapshot();
setInterval(refreshSnapshot, 2500);
