/**
 * Charts objects.
 */
let servicesChart = null;
let memoryChart = null;
let statisticsChart = null;
let systemHealthChart = null;
let signInsChart = null;
let slowestEndpointsChart = null;
let topApplicationsChart = null;
let multifactorProvidersChart = null;
let jvmThreadsChart = null;
let httpRequestResponsesChart = null;
let httpRequestsByUrlChart = null;
let auditEventsChart = null;
let threadDumpChart = null;

// Prometheus charts - dynamic storage
const prometheusCharts = {};
let prometheusAvailableMetrics = [];
let prometheusEndpointUrl = null;
let prometheusRefreshTimer = null;
let prometheusInitializationPromise = null;
let prometheusInitialized = false;

/**
 * The JVM threads chart configuration.
 *
 * Built fresh on every call because Chart.js takes ownership of the object it is handed.
 *
 * @returns {object} a new Chart.js configuration for the JVM threads chart
 */
function jvmThreadsChartConfiguration() {
    return {
        type: "bar",
        data: {
            labels: ["Daemon", "Live", "Peak", "Started", "States"],
            datasets: [{
                label: "JVM Thread Types",
                data: [0, 0, 0, 0, 0],
                fill: true,
                borderWidth: 2
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: {
                y: {
                    beginAtZero: true,
                    stacked: true,
                    ticks: {
                        precision: 0
                    }
                },
                x: {
                    stacked: true,
                    grid: {
                        display: false
                    }
                }
            }
        }
    };
}

function cloneChartValue(value, seen = new WeakSet()) {
    if (typeof value === "function" || value === null || typeof value !== "object") {
        return value;
    }
    if (seen.has(value)) {
        return undefined;
    }
    seen.add(value);
    let copy;
    if (Array.isArray(value)) {
        copy = value.map(entry => cloneChartValue(entry, seen));
    } else {
        copy = {};
        for (const [key, entry] of Object.entries(value)) {
            const cloned = cloneChartValue(entry, seen);
            if (cloned !== undefined) {
                copy[key] = cloned;
            }
        }
    }
    seen.delete(value);
    return copy;
}

/**
 * Keeps an enlarged copy of a chart current: each time the chart is updated, the copy takes its data, until the copy
 * is let go. A full copy also takes the colors and scales; a data-only copy keeps its own look and takes the labels and
 * values.
 *
 * @param source the chart on the page
 * @param copy the enlarged copy
 * @param dataOnly whether the copy keeps its own look
 */
function followPalantirChart(source, copy, dataOnly = false) {
    if (!source || !copy) {
        return;
    }
    source.$palantirCopies = source.$palantirCopies ?? new Map();
    source.$palantirCopies.set(copy, dataOnly);
}

function unfollowPalantirChart(source, copy) {
    source?.$palantirCopies?.delete(copy);
}

function updatePalantirChartCopy(source, copy, dataOnly) {
    if (dataOnly) {
        copy.data.labels = cloneChartValue(source.data.labels ?? []);
        source.data.datasets.forEach((dataset, index) => {
            if (copy.data.datasets[index]) {
                copy.data.datasets[index].data = cloneChartValue(dataset.data);
                copy.data.datasets[index].label = dataset.label;
            }
        });
    } else {
        copy.data = cloneChartValue(source.data);
        copy.config.options.scales = cloneChartValue(source.config.options?.scales ?? {});
    }
    copy.update("none");
}

const palantirChartCopyPlugin = {
    id: "palantirChartCopy",
    afterUpdate(chart) {
        chart.$palantirCopies?.forEach((dataOnly, copy) => {
            try {
                updatePalantirChartCopy(chart, copy, dataOnly);
            } catch (error) {
                console.debug("Palantir could not update an enlarged chart", error);
                chart.$palantirCopies.delete(copy);
            }
        });
    }
};

function showSystemStatusChartDialog(chart, title) {
    if (!chart) {
        return;
    }
    $("#systemStatusChartDialog").remove();

    const dialogHtml = `
        <div id="systemStatusChartDialog" class="system-status-chart-dialog" title="${title}">
            <canvas id="systemStatusChartDialogCanvas"></canvas>
        </div>`;
    $("body").append(dialogHtml);

    $("#systemStatusChartDialog").dialog({
        modal: true,
        width: Math.min($(window).width() * 0.9, 1400),
        height: Math.min($(window).height() * 0.85, 820),
        resizable: true,
        close: function () {
            if (window.systemStatusDialogChart) {
                unfollowPalantirChart(chart, window.systemStatusDialogChart);
                window.systemStatusDialogChart.destroy();
                window.systemStatusDialogChart = null;
            }
            $(this).dialog("destroy").remove();
        },
        open: function () {
            const canvas = document.getElementById("systemStatusChartDialogCanvas");
            if (!canvas) {
                return;
            }
            const options = cloneChartValue(chart.config.options ?? chart.options ?? {});
            options.responsive = true;
            options.maintainAspectRatio = false;
            options.plugins = options.plugins ?? {};
            options.plugins.title = {
                ...(options.plugins.title ?? {}),
                display: true,
                text: options.plugins.title?.text || title,
                font: {size: 18}
            };
            window.systemStatusDialogChart = new Chart(canvas.getContext("2d"), {
                type: chart.config.type,
                data: cloneChartValue(chart.data),
                options,
                plugins: chart.config.plugins ?? []
            });
            followPalantirChart(chart, window.systemStatusDialogChart);
        }
    });
}

function makeSystemStatusChartClickable(canvasId, chartAccessor, title) {
    const canvas = document.getElementById(canvasId);
    const cell = canvas?.closest(".mdc-layout-grid__cell");
    if (!cell) {
        return;
    }
    cell.classList.add("system-status-chart-cell");
    cell.setAttribute("role", "button");
    cell.setAttribute("tabindex", "0");
    cell.setAttribute("aria-label", `Open ${title} chart`);
    const open = () => showSystemStatusChartDialog(chartAccessor(), title);
    cell.addEventListener("click", open);
    cell.addEventListener("keydown", event => {
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            open();
        }
    });
}

/**
 * Build a chart only when its canvas is present on the page.
 *
 * Tab fragments are rendered conditionally -- a non-admin never receives the system or tasks
 * panels -- and tabs are now initialized on first activation, so a chart's canvas may legitimately
 * be missing. Returning null keeps the caller's assignment harmless instead of throwing on
 * getContext of a null element.
 *
 * @param canvasId the canvas element id backing the chart
 * @param configuration the Chart.js configuration
 * @returns {Chart|null} the chart, or null when the canvas is absent
 */
/**
 * A color of the chart palette, taken from the theme so charts match Palantir in light and dark mode. Meant to be
 * used as a scriptable color, so a chart picks up the theme in force each time it is drawn.
 *
 * @param {number} index the position in the palette; it wraps around
 * @param {number} alpha the opacity, from 0 to 1
 * @returns {string} the color
 */
function palantirChartColor(index, alpha = 1) {
    const fallbacks = ["#2a9d8f", "#3a86d8", "#8a63d2", "#e08a2c", "#d1495b", "#6c7a89"];
    const step = Number.isInteger(index) ? index : 0;
    const position = ((step % fallbacks.length) + fallbacks.length) % fallbacks.length;
    const color = typeof PalantirTheme !== "undefined"
        ? PalantirTheme.color(`--palantir-chart-${position + 1}`, fallbacks[position])
        : fallbacks[position];
    if (alpha >= 1) {
        return color;
    }
    const hex = color.match(/^#([0-9a-f]{6})$/i);
    if (hex) {
        const value = parseInt(hex[1], 16);
        return `rgba(${(value >> 16) & 255}, ${(value >> 8) & 255}, ${value & 255}, ${alpha})`;
    }
    const rgb = color.match(/^rgba?\((\d+),\s*(\d+),\s*(\d+)/i);
    return rgb ? `rgba(${rgb[1]}, ${rgb[2]}, ${rgb[3]}, ${alpha})` : color;
}

/**
 * A health color, translucent when asked, for charts whose bars mean success or failure.
 *
 * @param {string} status the health status the color stands for
 * @param {number} alpha the opacity, from 0 to 1
 * @returns {string} the color
 */
function palantirStatusColor(status, alpha = 1) {
    const color = palantirHealthColor(status);
    if (alpha >= 1) {
        return color;
    }
    const rgb = color.match(/^rgba?\((\d+),\s*(\d+),\s*(\d+)/i);
    return rgb ? `rgba(${rgb[1]}, ${rgb[2]}, ${rgb[3]}, ${alpha})` : color;
}

/**
 * A chart that shows one series names it in a title rather than in a legend with a single entry; a chart with several
 * series keeps its legend. Charts that set their own legend or title are left as they are.
 */
const palantirSingleSeriesPlugin = {
    id: "palantirSingleSeries",
    beforeUpdate(chart) {
        if (chart.$palantirSingleSeries === undefined) {
            const configured = chart.config.options?.plugins ?? {};
            chart.$palantirSingleSeries = configured.legend?.display === undefined && configured.title?.display === undefined;
        }
        if (!chart.$palantirSingleSeries) {
            return;
        }
        const datasets = chart.data.datasets ?? [];
        const single = datasets.length === 1 && Boolean(datasets[0].label);
        chart.options.plugins.legend.display = !single;
        chart.options.plugins.title.display = single;
        chart.options.plugins.title.text = single ? datasets[0].label : "";
    }
};

function createPalantirChart(canvasId, configuration) {
    const canvas = document.getElementById(canvasId);
    if (!canvas) {
        return null;
    }
    configuration.plugins = [...(configuration.plugins ?? []), palantirSingleSeriesPlugin];
    const chart = new Chart(canvas.getContext("2d"), configuration);
    chart.update();
    return chart;
}

/**
 * Charts owned by the Tasks tab.
 */
async function initializeTasksCharts() {
    threadDumpChart = createPalantirChart("threadDumpChart", {
        type: "bar",
        options: {
            responsive: true,
            maintainAspectRatio: false,
            scales: {
                y: {
                    beginAtZero: true,
                    ticks: {
                        precision: 0
                    }
                },
                x: {
                    grid: {
                        display: false
                    }
                }
            }
        }
    });

    jvmThreadsChart = createPalantirChart("jvmThreadsChart", jvmThreadsChartConfiguration());
}

/**
 * Charts owned by the Applications tab.
 */
/**
 * A horizontal bar chart of counts per target, such as sign-ins per application or multifactor authentication per
 * provider, longest bar first; the tooltip names the target in full. When a bar can be selected, clicking it calls
 * back with the target, in the chart on the page and in its enlarged copy alike, the pointer shows it can be clicked,
 * and the tooltip says what a click does.
 *
 * @param canvasId the canvas
 * @param title the title drawn above the bars, or nothing when the page shows its own heading
 * @param label what the bars count
 * @param onSelect called with the target of a clicked bar; bars cannot be clicked without it
 * @returns {Chart|null} the chart, or null when the canvas is not on the page
 */
function createPalantirCountsByTargetChart(canvasId, title, label, onSelect = null) {
    const selection = typeof onSelect === "function"
        ? {
            onClick: (event, elements, chart) => {
                const target = elements.length > 0 ? chart.data.targetIds?.[elements[0].index] : undefined;
                if (target !== undefined) {
                    onSelect(target);
                }
            },
            onHover: (event, elements) => {
                if (event.native?.target) {
                    event.native.target.style.cursor = elements.length > 0 ? "pointer" : "";
                }
            }
        }
        : {};
    return createPalantirChart(canvasId, {
        type: "bar",
        data: {
            labels: [],
            datasets: [{
                label,
                data: []
            }]
        },
        options: {
            ...selection,
            indexAxis: "y",
            responsive: true,
            maintainAspectRatio: false,
            scales: {
                x: {
                    beginAtZero: true,
                    ticks: {
                        precision: 0
                    }
                },
                y: {
                    grid: {
                        display: false
                    },
                    ticks: {
                        callback(value) {
                            const text = String(this.getLabelForValue(value));
                            return text.length > 32 ? `${text.slice(0, 31)}…` : text;
                        }
                    }
                }
            },
            plugins: {
                legend: {
                    display: false
                },
                title: {
                    display: Boolean(title),
                    text: title ?? ""
                },
                tooltip: {
                    callbacks: {
                        title: items => items[0]?.chart.data.targets?.[items[0].dataIndex] ?? items[0]?.label,
                        footer: items => typeof onSelect === "function" && items.length > 0
                            ? items[0].chart.data.hints?.[items[0].dataIndex] ?? ""
                            : ""
                    }
                }
            }
        }
    });
}

const palantirApplicationNames = new Map();
const palantirApplicationSightings = new Map();
let palantirApplicationsListedAt = 0;
let palantirApplicationSightingClock = 0;

/**
 * Note what reading one application on its own found: whether it exists, and when, so the newest observation decides.
 *
 * @param {string} id the id of the application
 * @param {boolean} exists whether the server had it
 */
function palantirSawApplication(id, exists) {
    palantirApplicationSightings.set(String(id), {exists, at: ++palantirApplicationSightingClock});
}

/**
 * Note that the applications were listed just now; what an earlier reading on its own found counts for less.
 */
function palantirListedApplications() {
    palantirApplicationsListedAt = ++palantirApplicationSightingClock;
}

/**
 * The name of an application by its id: from the applications Palantir already listed, or read once and kept.
 *
 * @param {string} id the id of the application
 * @returns {Promise<string>} its name, or one made of its id when it is gone or cannot be read
 */
async function palantirApplicationName(id) {
    const known = typeof registeredServicesById !== "undefined" ? registeredServicesById.get(String(id))?.name : null;
    if (known) {
        return known;
    }
    if (!palantirApplicationNames.has(id)) {
        palantirApplicationNames.set(id, new Promise(resolve => {
            if (!CasActuatorEndpoints.registeredServices()) {
                resolve(`Application ${id}`);
                return;
            }
            $.get(`${CasActuatorEndpoints.registeredServices()}/${encodeURIComponent(id)}`)
                .done(service => {
                    palantirSawApplication(id, true);
                    resolve((Array.isArray(service) ? service[1]?.name : service?.name) || `Application ${id}`);
                })
                .fail(xhr => {
                    if (xhr.status === 404) {
                        palantirSawApplication(id, false);
                    }
                    resolve(`Application ${id}`);
                });
        }));
    }
    return palantirApplicationNames.get(id);
}

/**
 * Draw counts per target, the ten largest, with the names given for them.
 *
 * @param chart the chart
 * @param counts the counts, each with a target and a count
 * @param names the names of the targets, in the order drawn; the target itself when missing
 * @returns {Array} the targets drawn and their totals
 */
function drawPalantirCountsByTarget(chart, counts, names = []) {
    const totals = new Map();
    counts.forEach(count => totals.set(count.target, (totals.get(count.target) ?? 0) + (Number(count.count) || 0)));
    const top = [...totals.entries()].sort((first, second) => second[1] - first[1]).slice(0, 10);
    chart.data.labels = top.map(([target], index) => names[index] ?? target);
    chart.data.targetIds = top.map(([target]) => target);
    chart.data.targets = top.map(([target], index) => names[index] && names[index] !== target ? `${names[index]} (${target})` : target);
    chart.data.datasets[0].data = top.map(([, total]) => total);
    chart.update();
    top.measured = totals.size;
    return top;
}

/**
 * Whether an application counted in the audit trail is gone. Only reading it on its own can say so, with a 404: the
 * list of applications leaves out some that exist, such as CAS's own, so not being listed is no evidence. The newest
 * observation wins: a deletion found after the list was read stands until the applications are listed again with it,
 * and an application listed again after an earlier 404 is no longer reported gone.
 *
 * @param {string} id the id of the application
 * @returns {boolean} true when it no longer exists
 */
function palantirApplicationIsGone(id) {
    const sighting = palantirApplicationSightings.get(String(id));
    const listed = typeof registeredServicesById !== "undefined" && registeredServicesById.has(String(id));
    if (listed && (!sighting || palantirApplicationsListedAt > sighting.at)) {
        return false;
    }
    return sighting !== undefined && !sighting.exists;
}

/**
 * Open the definition of an application, from the Top applications chart, its list, the audit log or Home, in the
 * application wizard, the way the Edit button of its card does, closing an enlarged copy of the chart first. Getting
 * the applications page ready, building the wizard and reading the application's definition happen at the same time
 * rather than one after the other, so the wizard shows as soon as the slowest of them is done. Whether the application
 * still exists is decided by that read, not by the list of applications read earlier: one CAS no longer has says so
 * instead.
 *
 * @param {string} id the id of the application
 */
async function openTopApplication(id) {
    if (!CasActuatorEndpoints.registeredServices()) {
        return;
    }
    $(".palantir-magnifier.ui-dialog-content").dialog("close");
    const definition = Promise.resolve($.get(`${CasActuatorEndpoints.registeredServices()}/${encodeURIComponent(id)}`))
        .then(response => ({response}), xhr => ({xhr}));
    await Promise.all([
        PalantirScripts.load("applications").then(() => buildRegisteredServiceWizardFields(), () => undefined),
        initializeDashboardTab(Tabs.APPLICATIONS)
    ]);
    const {response, xhr} = await definition;
    if (response !== null && typeof response === "object") {
        palantirSawApplication(id, true);
    } else if (!xhr || xhr.status === 404) {
        palantirSawApplication(id, false);
        Swal.fire({
            icon: "info",
            title: "This Application No Longer Exists",
            text: `Application ${id} was deleted; what the audit log recorded about it is kept.`
        });
        return;
    }
    if (xhr) {
        displayBanner(xhr);
        return;
    }
    if (typeof PalantirServiceEditor !== "undefined") {
        PalantirServiceEditor.openApplicationInWizard(response);
    }
}

/**
 * The applications of the chart as a list of buttons under it, so they can be opened from the keyboard too, and the
 * hint the chart's tooltips give for each bar.
 *
 * @param {Array} top the applications drawn and their sign-ins
 * @param {string[]} names their names, in the same order; empty while they are being read
 */
function showTopApplications(top, names) {
    topApplicationsChart.data.hints = top.map(([target]) => palantirApplicationIsGone(target)
        ? "This application no longer exists"
        : "Click to open the application");
    const list = $("#topApplicationsList").empty();
    top.forEach(([target, total], index) => {
        const gone = palantirApplicationIsGone(target);
        list.append($("<li>").append($("<button>", {
            type: "button",
            class: `palantir-top-applications__item${gone ? " is-gone" : ""}`,
            "data-top-application": target,
            title: gone ? "This application no longer exists" : "Open the application"
        })
            .append($("<span>", {text: names[index] ?? `Application ${target}`}))
            .append($("<b>", {text: Number(total).toLocaleString()}))));
    });
}

let topApplicationsRequestPending = false;
let topApplicationsCounted = 0;

/**
 * Read sign-ins per application over the last two hours for the Top Applications chart on the applications page,
 * counted by the audit storage from the application each sign-in names, and show the applications by name. Refreshed
 * once a minute while the page is shown; hidden when the audit storage cannot count.
 */
function refreshTopApplications() {
    const card = $("#topApplicationsChartTitle").closest(".palantir-chart-card");
    if (!CasActuatorEndpoints.auditLog() || !topApplicationsChart) {
        card.prop("hidden", true);
        return;
    }
    if (topApplicationsRequestPending) {
        return;
    }
    topApplicationsRequestPending = true;
    $.get(`${CasActuatorEndpoints.auditLog()}/summary`, {interval: "PT2H", actions: "AUTHENTICATION_SUCCESS", groupBy: "target"}, response => {
        topApplicationsCounted = Date.now();
        if (!response?.supported) {
            card.prop("hidden", true);
            return;
        }
        card.prop("hidden", false);
        const counts = (response.counts ?? []).filter(count => count.target && count.action === "AUTHENTICATION_SUCCESS");
        const top = drawPalantirCountsByTarget(topApplicationsChart, counts);
        $("#topApplicationsChartStatus").text(top.length === 0
            ? "No sign-ins to a known application in the last 2 hours."
            : `Sign-ins over the last 2 hours, top ${top.length} of ${top.measured} applications · every minute`);
        showTopApplications(top, []);
        Promise.all(top.map(([target]) => palantirApplicationName(target))).then(names => {
            drawPalantirCountsByTarget(topApplicationsChart, counts, names);
            showTopApplications(top, names);
        });
    }).fail(() => {
        topApplicationsCounted = Date.now();
        $("#topApplicationsChartStatus").text("Sign-ins could not be counted just now; trying again in a minute.");
    }).always(() => topApplicationsRequestPending = false);
}

async function initializeApplicationsCharts() {
    servicesChart = createPalantirChart("servicesChart", {
        type: "bar",
        data: {
            labels: [
                "CAS",
                "SAML2",
                "OAuth",
                "OpenID Connect",
                "Ws-Federation"
            ],
            datasets: [{
                label: "Registered Services",
                data: [0, 0, 0, 0, 0]
            }]
        },
        options: {
            responsive: true,
            scales: {
                y: {
                    beginAtZero: true,
                    ticks: {
                        precision: 0
                    }
                },
                x: {
                    grid: {
                        display: false
                    }
                }
            }
        }
    });

    topApplicationsChart = createPalantirCountsByTargetChart("topApplicationsChart", null, "Sign-ins", openTopApplication);
    $("#topApplicationsList").off("click").on("click", "[data-top-application]", event =>
        openTopApplication(String(event.currentTarget.dataset.topApplication)));
    refreshTopApplications();
    PalantirPolling.every("top applications", refreshTopApplications,
        {tab: Tabs.APPLICATIONS, panel: "#applications-tab", when: () => Date.now() - topApplicationsCounted >= 60000});
}

/**
 * Charts owned by the System tab.
 */
async function initializeSystemCharts() {
    memoryChart = createPalantirChart("memoryChart", {
        type: "bar",
        data: {
            labels: ["Used", "Allocated", "Maximum"],
            datasets: [{
                label: "Heap Memory",
                data: [0, 0, 0],
                backgroundColor: context => palantirChartColor([0, 1, 5][context.dataIndex] ?? context.dataIndex, .45),
                borderColor: context => palantirChartColor([0, 1, 5][context.dataIndex] ?? context.dataIndex),
                borderWidth: 2,
                borderRadius: 4
            }]
        },
        options: {
            indexAxis: "y",
            scales: {
                x: {
                    beginAtZero: true,
                    ticks: {
                        callback: value => `${Number(value).toLocaleString()} GB`
                    }
                },
                y: {
                    grid: {
                        display: false
                    }
                }
            },
            plugins: {
                tooltip: {
                    callbacks: {
                        label: context => `${Number(context.parsed.x).toFixed(2)} GB`
                    }
                }
            }
        }
    });

    statisticsChart = createPalantirChart("statisticsChart", {
        type: "bar",
        data: {
            labels: ["All Tickets"],
            datasets: [{
                label: "Ticket Registry",
                data: [0],
                backgroundColor: context => palantirChartColor(context.dataIndex, .45),
                borderColor: context => palantirChartColor(context.dataIndex),
                borderWidth: 2,
                borderRadius: 4
            }]
        },
        options: {
            indexAxis: "y",
            scales: {
                x: {
                    beginAtZero: true,
                    ticks: {
                        precision: 0
                    }
                },
                y: {
                    grid: {
                        display: false
                    }
                }
            },
            plugins: {
                tooltip: {
                    callbacks: {
                        title: items => items[0]?.chart.data.ticketTypes?.[items[0].dataIndex] ?? items[0]?.label
                    }
                }
            }
        }
    });
    auditEventsChart = createPalantirChart("auditEventsChart", {
        type: "bar",
        options: {
            scales: {
                x: {grid: {display: false}},
                y: {beginAtZero: true, ticks: {precision: 0}}
            },
            plugins: {
                title: {
                    display: true,
                    text: "Audit Events"
                }
            }
        }
    });

    httpRequestResponsesChart = createPalantirChart("httpRequestResponsesChart", {
        type: "bar",
        data: {
            datasets: [
                {
                    data: [{x: "N/A", y: 0}, {x: "N/A", y: 0}],
                    label: "Success",
                    backgroundColor: () => palantirStatusColor("UP", .45),
                    borderColor: () => palantirStatusColor("UP")
                },
                {
                    data: [{x: "N/A", y: 0}, {x: "N/A", y: 0}],
                    label: "Failure",
                    backgroundColor: () => palantirStatusColor("DOWN", .45),
                    borderColor: () => palantirStatusColor("DOWN")
                }
            ]
        },
        options: {
            scales: {
                x: {grid: {display: false}},
                y: {beginAtZero: true, ticks: {precision: 0}}
            },
            plugins: {
                title: {
                    display: true,
                    text: "HTTP Requests/Responses (Date)"
                }
            }
        }
    });

    httpRequestsByUrlChart = createPalantirChart("httpRequestsByUrlChart", {
        type: "bar",
        data: {
            datasets: [
                {
                    data: [{x: "N/A", y: 0}, {x: "N/A", y: 0}],
                    label: "Success",
                    backgroundColor: () => palantirStatusColor("UP", .45),
                    borderColor: () => palantirStatusColor("UP")
                },
                {
                    data: [{x: "N/A", y: 0}, {x: "N/A", y: 0}],
                    label: "Failure",
                    backgroundColor: () => palantirStatusColor("DOWN", .45),
                    borderColor: () => palantirStatusColor("DOWN")
                }
            ]
        },
        options: {
            scales: {
                x: {grid: {display: false}},
                y: {beginAtZero: true, ticks: {precision: 0}}
            },
            plugins: {
                title: {
                    display: true,
                    text: "HTTP Requests/Responses (URL)"
                }
            }
        }
    });

    systemHealthChart = createPalantirChart("systemHealthChart", {
        type: "bar",
        data: {
            datasets: [{
                label: "System Health",
                borderWidth: 2,
                borderRadius: 4
            }]
        },
        options: {
            indexAxis: "y",
            scales: palantirHealthScales(false),
            plugins: {
                legend: {
                    display: false
                },
                title: {
                    display: true,
                    text: "System Health · Time Each Check Took"
                }
            }
        }
    });

    signInsChart = createPalantirChart("signInsChart", {
        type: "bar",
        data: {
            labels: [],
            datasets: [
                {
                    label: "Succeeded",
                    data: [],
                    stack: "sign-ins",
                    backgroundColor: () => palantirStatusColor("UP", .45),
                    borderColor: () => palantirStatusColor("UP")
                },
                {
                    label: "Failed",
                    data: [],
                    stack: "sign-ins",
                    backgroundColor: () => palantirStatusColor("DOWN", .45),
                    borderColor: () => palantirStatusColor("DOWN")
                },
                {
                    label: "Throttled",
                    data: [],
                    stack: "sign-ins",
                    backgroundColor: () => palantirStatusColor("WARN", .45),
                    borderColor: () => palantirStatusColor("WARN")
                },
                {
                    type: "line",
                    label: "Multifactor Triggered",
                    data: [],
                    stack: "multifactor",
                    order: -1,
                    tension: .3,
                    pointRadius: 0,
                    pointHoverRadius: 4,
                    backgroundColor: () => palantirChartColor(2, .15),
                    borderColor: () => palantirChartColor(2)
                }
            ]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            interaction: {
                mode: "index",
                intersect: false
            },
            scales: {
                x: {
                    stacked: true,
                    grid: {
                        display: false
                    },
                    ticks: {
                        maxRotation: 0,
                        autoSkip: true
                    }
                },
                y: {
                    stacked: true,
                    beginAtZero: true,
                    ticks: {
                        precision: 0
                    }
                }
            },
            plugins: {
                title: {
                    display: true,
                    text: "Sign-Ins · Last 2 Hours"
                },
                legend: {
                    labels: {
                        sort: (first, second) => first.datasetIndex - second.datasetIndex
                    }
                },
                tooltip: {
                    callbacks: {
                        title: items => items[0]?.chart.data.hours?.[items[0].dataIndex] ?? items[0]?.label
                    }
                }
            }
        }
    });

    multifactorProvidersChart = createPalantirCountsByTargetChart("multifactorProvidersChart", "Multifactor by Provider · last 2 hours", "Triggered");

    slowestEndpointsChart = createPalantirChart("slowestEndpointsChart", {
        type: "bar",
        data: {
            labels: [],
            datasets: [
                {
                    label: "Average",
                    data: [],
                    backgroundColor: () => palantirChartColor(1, .45),
                    borderColor: () => palantirChartColor(1)
                },
                {
                    label: "Longest Recently",
                    data: [],
                    backgroundColor: () => palantirChartColor(3, .45),
                    borderColor: () => palantirChartColor(3)
                }
            ]
        },
        options: {
            indexAxis: "y",
            responsive: true,
            maintainAspectRatio: false,
            scales: {
                x: {
                    beginAtZero: true,
                    ticks: {
                        callback: value => `${Number(value).toLocaleString()} ms`
                    }
                },
                y: {
                    grid: {
                        display: false
                    },
                    ticks: {
                        callback(value) {
                            const label = String(this.getLabelForValue(value));
                            return label.length > 40 ? `${label.slice(0, 39)}…` : label;
                        }
                    }
                }
            },
            plugins: {
                title: {
                    display: true,
                    text: "Slowest Endpoints"
                },
                tooltip: {
                    callbacks: {
                        footer: items => {
                            const endpoint = items[0]?.chart.data.endpoints?.[items[0].dataIndex];
                            return endpoint
                                ? `${Number(endpoint.count).toLocaleString()} requests · ${Number(endpoint.errors).toLocaleString()} server errors`
                                : "";
                        },
                        label: context => `${context.dataset.label}: ${Number(context.parsed.x).toLocaleString(undefined, {maximumFractionDigits: 1})} ms`
                    }
                }
            }
        }
    });

    makeSystemStatusChartClickable("memoryChart", () => memoryChart, "Memory");
    makeSystemStatusChartClickable("statisticsChart", () => statisticsChart, "Ticket Registry");
    makeSystemStatusChartClickable("systemHealthChart", () => systemHealthChart, "System Health");
    makeSystemStatusChartClickable("multifactorProvidersChart", () => $("#multifactorProvidersChart").is(":visible") ? multifactorProvidersChart : null, "Multifactor by Provider");
    makeSystemStatusChartClickable("slowestEndpointsChart", () => $("#slowestEndpointsChart").is(":visible") ? slowestEndpointsChart : null, "Slowest Endpoints");
    makeSystemStatusChartClickable("signInsChart", () => $("#signInsChart").is(":visible") ? signInsChart : null, "Sign-ins");
    makeSystemStatusChartClickable("httpRequestResponsesChart", () => httpRequestResponsesChart, "HTTP Requests/Responses (Date)");
    makeSystemStatusChartClickable("httpRequestsByUrlChart", () => httpRequestsByUrlChart, "HTTP Requests/Responses (URL)");
    makeSystemStatusChartClickable("auditEventsChart", () => auditEventsChart, "Audit Events");

}

async function initializePrometheusCharts() {
    prometheusEndpointUrl = CasActuatorEndpoints.prometheus();

    if (!prometheusEndpointUrl) {
        return;
    }
    startPrometheusRefresh();
    await prometheusRefreshTimer();
}

async function initializePrometheusChartData() {
    if (prometheusInitialized) {
        return;
    }
    if (prometheusInitializationPromise) {
        return prometheusInitializationPromise;
    }

    prometheusInitializationPromise = (async () => {
        try {
            const response = await fetch(prometheusEndpointUrl);
            if (!response.ok) {
                displayBanner(response);
                return;
            }
            const metricsText = await response.text();
            const parsedMetrics = parsePrometheusMetrics(metricsText);
            prometheusAvailableMetrics = Object.keys(parsedMetrics).sort();

            for (const metricName of prometheusAvailableMetrics) {
                createPrometheusChart(metricName, parsedMetrics[metricName]);
            }
            prometheusInitialized = true;
        } catch (error) {
            displayBanner(error);
        }
    })();
    try {
        await prometheusInitializationPromise;
    } finally {
        prometheusInitializationPromise = null;
    }
}

function startPrometheusRefresh() {
    prometheusRefreshTimer ??= PalantirPolling.every("Prometheus charts", refreshPrometheusCharts,
        {tab: Tabs.SYSTEM, panel: "#prometheusmetrics-tab", status: "#prometheusmetrics-tab"});
}

async function refreshPrometheusCharts() {
    if (!isPalantirPollingContextActive(Tabs.SYSTEM, "#prometheusmetrics-tab")) {
        return null;
    }
    if (!prometheusInitialized) {
        await initializePrometheusChartData();
        return prometheusInitialized;
    }
    return fetchAndUpdateAllCharts();
}

async function fetchAndUpdateAllCharts() {
    if (!isPalantirPollingContextActive(Tabs.SYSTEM, "#prometheusmetrics-tab")
        || Object.keys(prometheusCharts).length === 0) {
        return null;
    }

    try {
        const response = await fetch(prometheusEndpointUrl);
        if (!response.ok) {
            console.error(`Prometheus metrics could not be read: ${response.status}`);
            return false;
        }

        const metricsText = await response.text();
        const parsedMetrics = parsePrometheusMetrics(metricsText);

        for (const metricName of Object.keys(prometheusCharts)) {
            updatePrometheusChart(metricName, parsedMetrics[metricName]);
        }
    } catch (error) {
        console.error(error);
        return false;
    }
    await updateNavigationSidebar();
    return true;
}

function parsePrometheusMetrics(text) {
    const metrics = {};
    const lines = text.split("\n");

    for (const line of lines) {
        if (line.startsWith("#") || line.trim() === "") {
            continue;
        }

        // Parse: metric_name{labels} value
        const match = line.match(/^([a-zA-Z_:][a-zA-Z0-9_:]*)(\{[^}]*\})?\s+([0-9.eE+-]+|NaN|Inf|-Inf)$/);
        if (match) {
            const metricName = match[1];
            const labels = match[2] || "";
            const value = parseFloat(match[3]);

            if (!metrics[metricName]) {
                metrics[metricName] = [];
            }
            metrics[metricName].push({ labels, value });
        }
    }

    return metrics;
}

function determinePrometheusChartType(metricName) {
    const name = metricName.toLowerCase();
    if (name.endsWith("_count") || name.endsWith("_total") || name.endsWith("_sum") || name.endsWith("_max")) {
        return "bar";
    }
    return "line";
}

function createPrometheusChart(metricName, metricData) {
    const chartsRow = document.getElementById("prometheusChartsRow");
    if (!chartsRow || !metricData || metricData.length === 0) return;

    const chartId = `prometheusChart_${metricName.replace(/[^a-zA-Z0-9]/g, "_")}`;

    const chartCell = document.createElement("div");
    chartCell.className = "mdc-layout-grid__cell mdc-layout-grid__cell--span-4";
    chartCell.id = `${chartId}_container`;
    chartCell.style.cursor = "pointer";
    chartCell.title = "Click to enlarge";

    const header = document.createElement("div");
    header.className = "mb-1";
    header.innerHTML = `<h6 class="mb-0" title="${escapePalantirMarkup(metricName)}" style="font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">${escapePalantirMarkup(metricName)}</h6>`;

    const canvas = document.createElement("canvas");
    canvas.id = chartId;
    canvas.style.maxHeight = "150px";

    chartCell.appendChild(header);
    chartCell.appendChild(canvas);
    chartsRow.appendChild(chartCell);

    const labels = metricData.map(item => formatSeriesLabel(item.labels));
    const values = metricData.map(item => item.value);
    const colors = generateColors(metricData.length);

    const chartType = determinePrometheusChartType(metricName);
    const chartConfig = {
        labels: labels,
        values: values,
        colors: colors,
        metricName: metricName,
        chartType: chartType
    };

    const chart = new Chart(canvas.getContext("2d"), {
        type: chartType,
        data: {
            labels: labels,
            datasets: [{
                label: metricName,
                data: values,
                backgroundColor: metricData.map((item, index) => palantirChartColor(index, chartType === "line" ? .15 : .45)),
                borderColor: chartType === "line" ? colors[0] : colors,
                borderWidth: 2,
                fill: true,
                tension: 0.3,
                pointRadius: 2,
                pointHoverRadius: 4
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            animation: false,
            plugins: {
                legend: {
                    display: false
                },
                title: {
                    display: false
                }
            },
            scales: {
                x: {
                    display: metricData.length <= 5,
                    ticks: {
                        font: { size: 8 },
                        maxRotation: 45
                    }
                },
                y: {
                    beginAtZero: true,
                    ticks: {
                        font: { size: 9 }
                    }
                }
            }
        }
    });

    chartCell.addEventListener("click", () => {
        showMaximizedChart(chartConfig);
    });

    prometheusCharts[metricName] = chart;
}

function showMaximizedChart(chartConfig) {
    $("#prometheusChartDialog").remove();

    const dialogHtml = `
        <div id="prometheusChartDialog" title="${chartConfig.metricName}">
            <canvas id="prometheusChartDialogCanvas" style="width: 100%; height: 100%;"></canvas>
        </div>
    `;
    $("body").append(dialogHtml);

    $("#prometheusChartDialog").dialog({
        modal: true,
        width: Math.min($(window).width() * 0.85, 1200),
        height: Math.min($(window).height() * 0.8, 700),
        resizable: true,
        close: function() {
            if (window.prometheusDialogChart) {
                unfollowPalantirChart(prometheusCharts[chartConfig.metricName], window.prometheusDialogChart);
                window.prometheusDialogChart.destroy();
                window.prometheusDialogChart = null;
            }
            $(this).dialog("destroy").remove();
        },
        open: function() {
            const canvas = document.getElementById("prometheusChartDialogCanvas");
            if (canvas) {
                window.prometheusDialogChart = new Chart(canvas.getContext("2d"), {
                    type: chartConfig.chartType,
                    data: {
                        labels: chartConfig.labels,
                        datasets: [{
                            label: chartConfig.metricName,
                            data: chartConfig.values,
                            backgroundColor: chartConfig.colors.map((color, index) => palantirChartColor(index, chartConfig.chartType === "line" ? .15 : .45)),
                            borderColor: chartConfig.chartType === "line" ? chartConfig.colors[0] : chartConfig.colors,
                            borderWidth: 2,
                            fill: true,
                            tension: 0.3,
                            pointRadius: 4,
                            pointHoverRadius: 6
                        }]
                    },
                    options: {
                        responsive: true,
                        maintainAspectRatio: false,
                        plugins: {
                            legend: {
                                display: true,
                                position: "top"
                            },
                            title: {
                                display: true,
                                text: chartConfig.metricName,
                                font: { size: 16 }
                            }
                        },
                        scales: {
                            x: {
                                display: true,
                                ticks: {
                                    font: { size: 11 },
                                    maxRotation: 45
                                }
                            },
                            y: {
                                beginAtZero: true,
                                ticks: {
                                    font: { size: 11 }
                                }
                            }
                        }
                    }
                });
                followPalantirChart(prometheusCharts[chartConfig.metricName], window.prometheusDialogChart, true);
            }
        }
    });
}

function updatePrometheusChart(metricName, metricData) {
    const chart = prometheusCharts[metricName];
    if (!chart || !metricData) return;

    const labels = metricData.map(item => formatSeriesLabel(item.labels));
    const values = metricData.map(item => item.value);

    chart.data.labels = labels;
    chart.data.datasets[0].data = values;
    chart.update("none");
}

function formatSeriesLabel(labelsString) {
    if (!labelsString || labelsString === "") {
        return "value";
    }

    const parts = [];
    const matches = labelsString.matchAll(/(\w+)="([^"]+)"/g);
    for (const match of matches) {
        parts.push(match[2]);
    }

    if (parts.length === 0) {
        return labelsString;
    }

    const label = parts.join("/");
    return label.length > 20 ? `${label.substring(0, 17)}...` : label;
}

function generateColors(count) {
    return Array.from({length: count}, (value, index) => palantirChartColor(index));
}

/**
 * The value axis of a health chart. With timings, bars are as long as each check took, on a logarithmic scale that
 * starts below a millisecond so a check of a millisecond still shows beside one of seconds; without them every bar is full length and only its
 * color tells the status.
 *
 * @param {boolean} timed whether the checks come with how long they took
 * @returns {object} the scales of the chart
 */
const PALANTIR_HEALTH_MARKS = [1, 10, 100, 1000, 10000, 100000];

function palantirHealthScales(timed) {
    return timed
        ? {
            x: {
                type: "logarithmic",
                min: 0.5,
                grid: {
                    color: context => PALANTIR_HEALTH_MARKS.includes(Number(context.tick?.value)) ? PalantirTheme.chartColors.grid : "transparent"
                },
                ticks: {
                    maxRotation: 0,
                    autoSkip: false,
                    callback: value => PALANTIR_HEALTH_MARKS.includes(Number(value)) ? `${Number(value).toLocaleString()} ms` : ""
                }
            },
            y: {grid: {display: false}}
        }
        : {
            x: {min: 0, max: 1, ticks: {display: false}},
            y: {grid: {display: false}}
        };
}

/**
 * Builds a sentence describing what a chart currently shows.
 *
 * Chart.js paints into a canvas, which assistive technology can only report as
 * an unlabelled image. This reads the chart's own configuration and data, so
 * the description always matches what is on screen, including after a refresh.
 *
 * @param chart the Chart.js instance to describe
 * @param maxPoints how many data points to name per dataset before summarising
 * @returns {string} a description suitable for use as the canvas aria-label
 */
/**
 * The canvas label as the template authored it.
 *
 * The description this module writes ends up in aria-label, so reading aria-label back as the
 * heading on the next refresh would prepend the previous description to the new one and grow the
 * attribute without bound. The template's own label is captured once and reused instead.
 *
 * The cache is tested for presence rather than truthiness: a canvas built at runtime has no
 * aria-label, and an empty cached value read back as falsy would re-capture the description this
 * module had meanwhile written into the attribute.
 *
 * @param canvas the chart's canvas element
 * @returns {string} the original aria-label, or an empty string when the canvas had none
 */
function chartOriginalLabel(canvas) {
    if (!("chartOriginalLabel" in canvas.dataset)) {
        canvas.dataset.chartOriginalLabel = canvas.getAttribute("aria-label") ?? "";
    }
    return canvas.dataset.chartOriginalLabel;
}

function buildChartAccessibleDescription(chart, maxPoints = 8) {
    const canvas = chart?.canvas;
    if (!canvas) {
        return "";
    }
    const title = chart.options?.plugins?.title?.text
        || canvas.getAttribute("data-chart-title")
        || chartOriginalLabel(canvas)
        || "Chart";
    const heading = Array.isArray(title) ? title.join(" ") : String(title);
    const labels = chart.data?.labels ?? [];
    const datasets = chart.data?.datasets ?? [];
    if (datasets.length === 0) {
        return `${heading}. No data.`;
    }
    const parts = datasets.map(dataset => {
        const values = (dataset.data ?? []).map((value, index) => {
            const name = labels[index] ?? `point ${index + 1}`;
            const raw = value && typeof value === "object"
                ? (value.y ?? value.v ?? JSON.stringify(value))
                : value;
            return `${name} ${raw}`;
        });
        const shown = values.slice(0, maxPoints).join(", ");
        const rest = values.length > maxPoints ? `, and ${values.length - maxPoints} more` : "";
        const name = dataset.label ? `${dataset.label}: ` : "";
        return `${name}${shown}${rest}`;
    });
    return `${heading}. ${parts.join(". ")}.`;
}

/**
 * Keeps every canvas chart described for assistive technology.
 *
 * Registered once as a Chart.js plugin so it covers charts created anywhere,
 * including the Prometheus charts built at runtime and the maximised dialog
 * copies, without any call site having to remember to do it.
 *
 * @param chart the Chart.js instance that has just rendered or updated
 */
function applyChartAccessibleDescription(chart) {
    const canvas = chart?.canvas;
    if (!canvas) {
        return;
    }
    const description = buildChartAccessibleDescription(chart);
    if (description && canvas.getAttribute("aria-label") !== description) {
        canvas.setAttribute("role", "img");
        canvas.setAttribute("aria-label", description);
    }
}

/**
 * Gives every chart the look of the System Status charts: a series without its own colors takes the theme's chart
 * palette, translucent with a solid border, one color per bar when the chart shows a single series of bars and one per
 * series otherwise. Charts that pick their colors, such as health or success and failure, keep them.
 */
const palantirChartStylePlugin = {
    id: "palantirChartStyle",
    beforeUpdate(chart) {
        const datasets = chart.data.datasets ?? [];
        const line = chart.config.type === "line";
        const perItem = datasets.length === 1 && !line;
        datasets.forEach((dataset, position) => {
            if (dataset.backgroundColor !== undefined || dataset.borderColor !== undefined) {
                return;
            }
            const alpha = line ? .15 : .45;
            dataset.backgroundColor = perItem
                ? context => palantirChartColor(context.dataIndex, alpha)
                : () => palantirChartColor(position, alpha);
            dataset.borderColor = perItem
                ? context => palantirChartColor(context.dataIndex)
                : () => palantirChartColor(position);
        });
    }
};

/**
 * Whether a chart has anything to show: a value other than zero in any series. Points may be numbers or objects with
 * an x and a y.
 *
 * @param chart the chart
 * @returns {boolean} true when there is something to draw
 */
function palantirChartHasData(chart) {
    return (chart.data.datasets ?? []).some(dataset => (dataset.data ?? []).some(point => {
        const value = point !== null && typeof point === "object" ? point.y ?? point.x : point;
        return Number.isFinite(Number(value)) && Number(value) !== 0;
    }));
}

/**
 * A chart on a page is shown only once it has data: until then the card or cell that holds it is hidden, and it
 * comes back as soon as an update brings data. Enlarged copies, Prometheus charts, which are created from data, and
 * the metric explorer and the cards of the home page, which decide for themselves, are left alone.
 */
const palantirChartVisibilityPlugin = {
    id: "palantirChartVisibility",
    afterUpdate(chart) {
        const canvas = chart.canvas;
        if (!canvas || canvas.closest("#prometheusChartsRow, .ui-dialog, [class*='palantir-magnifier'], [class*='palantir-metrics'], .palantir-home__widget")) {
            return;
        }
        const holder = canvas.closest(".palantir-chart-card, .audit-actions-chart-card, .task-chart-cell, .mdc-layout-grid__cell");
        holder?.classList.toggle("palantir-chart-empty", !palantirChartHasData(chart));
    }
};

if (typeof Chart !== "undefined" && typeof Chart.register === "function") {
    Chart.defaults.elements.bar.borderWidth = 2;
    Chart.defaults.elements.bar.borderRadius = 4;
    Chart.register({
        id: "palantirChartAccessibility",
        afterUpdate: applyChartAccessibleDescription,
        afterRender: applyChartAccessibleDescription
    }, palantirChartStylePlugin, palantirChartCopyPlugin, palantirChartVisibilityPlugin);
}

/**
 * What an audit record was for: an application, by name, that opens its definition, or another target, such as a
 * multifactor provider, as it is recorded. Shared by the audit log and the activity of a user on the Users page.
 *
 * @param {string} target the target, or nothing
 * @returns {string} the cell
 */
function palantirAuditTarget(target) {
    if (!target) {
        return "<span class=\"audit-target-none\" aria-label=\"None\">—</span>";
    }
    const value = String(target);
    if (/^\d+$/.test(value) && CasActuatorEndpoints.registeredServices()) {
        const name = typeof registeredServicesById !== "undefined" ? registeredServicesById.get(value)?.name : null;
        return `<button type="button" class="audit-target-application" data-audit-application="${escapePalantirMarkup(value)}"
                    title="Open application ${escapePalantirMarkup(value)}">
                    <i class="mdi mdi-application-outline" aria-hidden="true"></i>
                    <span>${escapePalantirMarkup(name ?? `Application ${value}`)}</span>
                </button>`;
    }
    return `<code class="audit-target-value">${escapePalantirMarkup(value)}</code>`;
}

/**
 * Name the applications of the audit targets shown in a table that Palantir has not listed yet, reading each once, and
 * mark the ones that no longer exist.
 *
 * @param {string} table the table
 */
function namePalantirAuditTargetApplications(table) {
    if (typeof palantirApplicationName !== "function") {
        return;
    }
    $(table).find("[data-audit-application]").each((index, button) => {
        const id = button.dataset.auditApplication;
        palantirApplicationName(id).then(name => {
            $(button).find("span").text(name);
            if (typeof palantirApplicationIsGone === "function" && palantirApplicationIsGone(id)) {
                $(button).addClass("is-gone").attr("title", "This application no longer exists");
            }
        });
    });
}

/**
 * Open the application an audit target names, from any table that shows audit targets.
 *
 * @param {Event} event the click on the target
 */
function openPalantirAuditTargetApplication(event) {
    event.stopPropagation();
    const id = event.currentTarget.dataset.auditApplication;
    if (typeof openTopApplication === "function") {
        openTopApplication(id);
    } else if (typeof navigateToApplication === "function") {
        navigateToApplication(id);
    }
}
