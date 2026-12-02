/* global $, CAS_FEATURES, CasActuatorEndpoints, openRegisteredServiceWizardDialog,
   activateDashboardTab, currentActiveTab, Swal, Tabs, Chart, PalantirHome, topApplicationsChart, CasDiscoveryProfile,
   PalantirScripts, ace, Diff, initializeDashboardTab, openNewConfigurationPropertyDialog,
   PalantirLinks, PalantirPages, PalantirPanelFocus, registeredServicesById, navigateToApplication, PalantirCsrf,
   palantirOneAtATime, PalantirPolling, PalantirBusy, palantirSettings, forgetPalantirSettings, createInputField, createRegisteredServiceAttributeReleasePolicy,
   createRegisteredServiceAccessStrategy, createRegisteredServiceExpirationPolicy, populateWizardFromServiceDefinition,
   PalantirWizardSuggestions, calculateCvssScore, normalizeHttpExchange, formatMemoryBytes, PalantirStartupTimeline,
   PalantirModules, PalantirDashboardConfiguration, initializeThrottlesOperations, showSamlMetadataManager, PalantirMetrics, PalantirApplicationAccess, PalantirApplicationDetail, openTopApplication */
const assert = require("assert");
const path = require("path");
const cas = require("../../cas.js");

const DASHBOARD_URL = "https://localhost:8443/cas/palantir/dashboard";

const TABS = [
    {index: 0, label: "Applications", button: "#applicationsTabButton", tabs: "applications-tabs", tables: ["applicationsTable", "entityHistoryTable"]},
    {index: 1, label: "System", button: "#systemTabButton", tabs: "system-tabs", tables: ["systemTable", "httpRequestMappingsTable"]},
    {index: 2, label: "Tickets", button: "#ticketsTabButton", tabs: "tickets-tabs", tables: []},
    {index: 3, label: "Tasks", button: "#tasksTabButton", tabs: "tasks-tabs", tables: ["scheduledTasksTable", "threadDumpTable"]},
    {index: 4, label: "Access Strategy", button: "#accessStrategyTabButton", tabs: "accessstrategy-tabs", tables: ["accessStrategyAttributesTable"]},
    {index: 5, label: "Logs & Audits", button: "#loggingTabButton", tabs: "logging-tabs", tables: ["loggersTable", "auditEventsTable", {id: "casEventsTable", requires: "events"}]},
    {index: 6, label: "SSO Sessions", button: "#ssoSessionsTabButton", tabs: "ssosessions-tabs", tables: ["ssoSessionsTable", "springSessionsTable"]},
    {index: 7, label: "Configuration", button: "#configurationTabButton", tabs: "configuration-tabs", tables: ["configurationTable", "configPropsTable"]},
    {index: 8, label: "Attribute Resolution", button: "#personDirectoryTabButton", tabs: "attributes-tab", tables: ["attributeDefinitionsTable", "attributeRepositoriesTable"]},
    {index: 9, label: "Authentication", button: "#authenticationTabButton", tabs: "authentication-tabs", tables: ["authenticationHandlersTable"]},
    {index: 10, label: "Consent", button: "#consentTabButton", tabs: null, tables: [{id: "consentTable", requires: "attributeConsent"}]},
    {index: 11, label: "Protocols", button: "#protocolsTabButton", tabs: "protocols-tabs", tables: []},
    {index: 12, label: "Throttles", button: "#throttlesTabButton", tabs: null, tables: ["throttlesTable"]},
    {index: 13, label: "MFA", button: "#mfaTabButton", tabs: "mfa-tabs", tables: ["mfaDevicesTable"]},
    {index: 14, label: "Multitenancy", button: "#tenantsTabButton", tabs: "tenancy-tabs", tables: ["tenantsTable"]},
    {index: 15, label: "Cluster", button: "#clusterTabButton", tabs: "cluster-tabs", tables: []},
    {index: 16, label: "Users", button: "#usersTabButton", tabs: null, tables: []},
    {index: 17, label: "Home", button: "#homeTabButton", tabs: null, tables: []}
];

/**
 * Record every uncaught error and console error for the whole run.
 *
 * Tabs, widgets and wizard sections are all built on demand now, and a builder that throws is
 * caught and logged rather than surfaced, so the console is the only place a broken panel shows up.
 *
 * @param page the puppeteer page
 * @returns {string[]} the live array failures are appended to
 */
function trackFailures(page) {
    const failures = [];
    page.on("pageerror", (error) => failures.push(`pageerror: ${error.message}`));
    page.on("console", (message) => {
        if (message.type() === "error") {
            const url = message.location()?.url;
            failures.push(url ? `console: ${message.text()} [${url}]` : `console: ${message.text()}`);
        }
    });
    page.on("response", (response) => {
        if (response.status() >= 400) {
            failures.push(`response: ${response.status()} ${response.request().method()} ${response.url()}`);
        }
    });
    return failures;
}

/**
 * Wait until the dashboard has finished starting up.
 *
 * The rail is only populated once the feature catalog resolves, so a visible dashboard means
 * initializePalantir got past the point where it decides which tabs exist.
 *
 * @param page the puppeteer page
 */
/**
 * Pages and applications have links: showing a page puts its key in the address, Back and Forward move between pages,
 * and opening a link shows the page, or reveals the application, it names. The page shown last is remembered by key.
 *
 * @param page the puppeteer page
 */
async function verifyLinks(page) {
    await cas.separator();
    const available = await page.evaluate(() => ["system", "applications"].every((key) => PalantirPages.available(Tabs.byKey(key))));
    if (!available) {
        await cas.logy("The System or Applications page is not offered; skipping the links");
        return;
    }
    await page.evaluate(() => PalantirPages.open(Tabs.SYSTEM));
    await page.waitForFunction(() => location.hash === "#system" && currentActiveTab === Tabs.SYSTEM.index, {timeout: 10000});
    await page.evaluate(() => PalantirPages.open(Tabs.APPLICATIONS));
    await page.waitForFunction(() => location.hash === "#applications" && currentActiveTab === Tabs.APPLICATIONS.index, {timeout: 10000});
    const remembered = await page.evaluate(() => localStorage.getItem("PalantirSelectedTab"));
    assert(remembered === "applications", `The page shown last is remembered as ${remembered}`);
    await page.goBack();
    await page.waitForFunction(() => location.hash === "#system" && currentActiveTab === Tabs.SYSTEM.index, {timeout: 10000});
    await page.goForward();
    await page.waitForFunction(() => location.hash === "#applications" && currentActiveTab === Tabs.APPLICATIONS.index, {timeout: 10000});
    await cas.logg("Showing pages puts their links in the address, and Back and Forward move between them");

    const id = await page.evaluate(() => [...registeredServicesById.keys()][0] ?? null);
    if (id === null) {
        await cas.logy("No application to link to; skipping the application link");
        return;
    }
    await cas.goto(page, `${DASHBOARD_URL}#applications/${id}`);
    await waitForDashboard(page);
    await page.waitForFunction((serviceId) => currentActiveTab === Tabs.APPLICATIONS.index
        && location.hash === `#applications/${serviceId}`
        && $("#applicationsTable").DataTable().rows(".selected").data().toArray().some((row) => String(row.serviceId) === serviceId),
    {timeout: 30000}, id);
    const link = await page.evaluate((serviceId) => PalantirLinks.url(Tabs.APPLICATIONS, serviceId), id);
    assert(link.endsWith(`/palantir/dashboard#applications/${id}`), link);
    await cas.logg(`A link to an application opens Applications with it selected: ${link}`);

    await page.waitForFunction(() => $("#applicationDetail").is(":visible") && $("#applicationsCards").is(":hidden"), {timeout: 10000});
    const detail = await page.evaluate((serviceId) => ({
        name: $("#applicationDetailName").text(),
        expected: registeredServicesById.get(serviceId)?.name ?? `Application ${serviceId}`,
        pattern: $("#applicationDetailDefinition dd code").first().text(),
        expectedPattern: registeredServicesById.get(serviceId)?.serviceId ?? "",
        actions: $("#applicationDetailActions [data-application-detail-action]").toArray().map((button) => button.dataset.applicationDetailAction),
        access: $("#applicationDetailAccess li").length
    }), id);
    await cas.log(`Application detail: ${JSON.stringify(detail)}`);
    assert(detail.name === detail.expected && detail.pattern === detail.expectedPattern);
    assert(detail.actions.includes("editWizard") && detail.actions.includes("copyLink") && detail.access > 0);
    await page.click("#applicationDetailBack");
    await page.waitForFunction(() => $("#applicationDetail").is(":hidden") && location.hash === "#applications", {timeout: 10000});
    await page.goBack();
    await page.waitForFunction((serviceId) => location.hash === `#applications/${serviceId}` && $("#applicationDetail").is(":visible"),
        {timeout: 10000}, id);
    await page.evaluate(() => PalantirPages.open(Tabs.SYSTEM));
    await page.waitForFunction(() => currentActiveTab === Tabs.SYSTEM.index, {timeout: 10000});
    await page.evaluate(() => PalantirPages.open(Tabs.APPLICATIONS));
    await page.waitForFunction(() => currentActiveTab === Tabs.APPLICATIONS.index && $("#applicationDetail").is(":hidden")
        && location.hash === "#applications", {timeout: 10000});
    await cas.logg("An application opens on its own page; the breadcrumb, Back and the rail move between it and the list");
    const facts = await page.evaluate(() => {
        const sso = (operator, ...strategies) => PalantirApplicationAccess.singleSignOn({
            "@class": "org.apereo.cas.services.ChainingRegisteredServiceAccessStrategy", operator,
            strategies: ["java.util.ArrayList", strategies.map((ssoEnabled) => ({
                "@class": "org.apereo.cas.services.DefaultRegisteredServiceAccessStrategy", ssoEnabled}))]
        });
        return {
            andDenied: sso("AND", true, false),
            orAllowed: sso("OR", true, false),
            mapped: PalantirApplicationDetail.attributeNames({"@class": "java.util.TreeMap", cn: "commonName", mail: ["java.util.ArrayList", ["mail"]]}),
            changed: PalantirApplicationDetail.changed({name: "a"}, {name: "a", theme: "staff"})
        };
    });
    await cas.log(`Application page facts: ${JSON.stringify(facts)}`);
    assert(facts.andDenied === false && facts.orAllowed === true);
    assert(JSON.stringify(facts.mapped) === JSON.stringify(["cn as commonName", "mail"]) && JSON.stringify(facts.changed) === JSON.stringify(["theme"]));
    const raced = await page.evaluate(async (serviceId) => {
        const opening = openTopApplication(serviceId);
        PalantirPages.open(Tabs.SYSTEM);
        await opening;
        return {tab: currentActiveTab, hash: location.hash};
    }, id);
    assert(raced.tab === 1 && raced.hash === "#system", `Moving on while an application is read keeps the newer page: ${JSON.stringify(raced)}`);
    await cas.goto(page, `${DASHBOARD_URL}#applications/${id}`);
    await waitForDashboard(page);
    await page.waitForFunction(() => $("#applicationDetail").is(":visible"), {timeout: 30000});

    const cancelled = await page.evaluate(() => {
        const banners = [];
        const banner = window.displayBanner;
        window.displayBanner = (message) => banners.push(String(message?.message ?? message));
        return Promise.all([navigateToApplication("987654321987"), PalantirLinks.follow("#applications")])
            .finally(() => {
                window.displayBanner = banner;
            })
            .then(() => ({banners, detail: $("#applicationDetail").is(":visible"), selected: $("#applicationsTable").DataTable().rows(".selected").count()
                + $("#applicationsCards .palantir-application-card.is-selected").length}));
    });
    assert(cancelled.banners.length === 0, `Going back to Applications stops the application still on its way: ${JSON.stringify(cancelled)}`);
    assert(cancelled.selected === 0 && !cancelled.detail, `Going back to Applications shows the list, with no application selected: ${JSON.stringify(cancelled)}`);
    await cas.logg("Following a link to Applications stops an application that was still being looked for");

    await cas.goto(page, `${DASHBOARD_URL}#system`);
    await waitForDashboard(page);
    await page.waitForFunction(() => currentActiveTab === Tabs.SYSTEM.index, {timeout: 30000});
    await page.evaluate(() => PalantirPages.open(Tabs.APPLICATIONS));
    await page.waitForFunction(() => currentActiveTab === Tabs.APPLICATIONS.index, {timeout: 10000});
}

/**
 * Check that a change sent with the browser's session needs the CSRF token, and that Palantir has the token to send.
 * The requests go around Palantir's own sending, which adds the token, and are expected to fail; their failures are
 * taken off the list of unexpected ones.
 *
 * @param page the puppeteer page
 * @param failures the failures recorded so far
 */
async function verifySessionWritesCarryToken(page, failures) {
    await cas.separator();
    const before = failures.length;
    const answers = await page.evaluate(() => {
        const send = (token) => new Promise((resolve) => {
            const xhr = new XMLHttpRequest();
            xhr.open("POST", CasActuatorEndpoints.health());
            if (token) {
                xhr.setRequestHeader("X-CSRF-TOKEN", token);
            }
            xhr.onloadend = () => resolve(xhr.status);
            xhr.send();
        });
        const token = PalantirCsrf.token();
        return Promise.all([send(null), send(token)]).then(([without, sent]) => ({token: token !== null, without, sent}));
    });
    failures.push(...failures.splice(before).filter((failure) => !/actuator\/health/.test(failure)));
    await cas.log(`A change sent with the session: ${JSON.stringify(answers)}`);
    assert(answers.token, "Palantir has the CSRF token to send");
    assert(answers.without === 403, `A change without the token is refused: ${answers.without}`);
    assert(answers.sent !== 403, `A change with the token gets past the check: ${answers.sent}`);
    await cas.logg("Changes made with the browser's session need the CSRF token, which Palantir sends");
}

/**
 * Check that a poll runs one at a time: calls made while its request is on its way start nothing new.
 *
 * @param page the puppeteer page
 */
async function verifyPollsDoNotPileUp(page) {
    const started = await page.evaluate(() => {
        let count = 0;
        let finish = null;
        const poll = palantirOneAtATime(() => {
            count++;
            return new Promise((resolve) => {
                finish = resolve;
            });
        });
        poll();
        poll();
        poll();
        const whileRunning = count;
        finish();
        return new Promise((resolve) => setTimeout(resolve, 0)).then(() => {
            poll();
            return {whileRunning, after: count};
        });
    });
    assert(started.whileRunning === 1 && started.after === 2, `Polls run one at a time: ${JSON.stringify(started)}`);
    await cas.logg("A slow poll is not started again while it is still on its way");

    const scheduled = await page.evaluate(() => {
        let runs = 0;
        let asked = 0;
        let applies = false;
        let finish = null;
        PalantirPolling.every("scenario", () => {
            runs++;
            return new Promise((resolve) => {
                finish = resolve;
            });
        }, {when: () => {
            asked++;
            return applies;
        }, every: 60000});
        const poll = PalantirPolling.polls.find((entry) => entry.name === "scenario");
        PalantirPolling.beat();
        const notDue = {asked, runs};
        poll.last -= 60000;
        PalantirPolling.beat();
        const whileHidden = {asked, runs};
        applies = true;
        PalantirPolling.beat();
        const askedAgain = asked;
        PalantirPolling.beat(true);
        const once = runs;
        PalantirPolling.beat(true);
        PalantirPolling.beat();
        const notAgain = runs;
        finish();
        PalantirPolling.polls = PalantirPolling.polls.filter((entry) => entry.name !== "scenario");
        return {notDue, whileHidden, askedAgain, once, notAgain};
    });
    assert(scheduled.notDue.asked === 0 && scheduled.notDue.runs === 0,
        `A poll that is not due is not asked whether it applies: ${JSON.stringify(scheduled)}`);
    assert(scheduled.whileHidden.asked === 1 && scheduled.whileHidden.runs === 0 && scheduled.askedAgain === 1,
        `A due poll that does not apply waits for a change of what is shown: ${JSON.stringify(scheduled)}`);
    assert(scheduled.once === 1 && scheduled.notAgain === 1,
        `The scheduler runs a poll once it applies, and not again before its time: ${JSON.stringify(scheduled)}`);
    const settings = await page.evaluate(() => {
        const before = palantirSettings() === palantirSettings();
        const stored = localStorage.getItem("PalantirSettings");
        localStorage.setItem("PalantirSettings", JSON.stringify({refreshInterval: 42}));
        const cached = palantirSettings().refreshInterval;
        forgetPalantirSettings();
        const fresh = palantirSettings().refreshInterval;
        if (stored === null) {
            localStorage.removeItem("PalantirSettings");
        } else {
            localStorage.setItem("PalantirSettings", stored);
        }
        forgetPalantirSettings();
        return {before, cached, fresh};
    });
    assert(settings.before && settings.cached !== 42000 && settings.fresh === 42000,
        `The settings are read once and again after they change: ${JSON.stringify(settings)}`);
    await cas.logg("The shared scheduler runs polls only when they apply, on their own clock");
}

/**
 * A lookup that fills a panel shows that it is busy in the panel, with a way to cancel it, and says in place why it
 * failed, rather than in a pop-up that blocks the dashboard; a panel that reads itself again shows when it last read
 * and can be paused. The failure the lookup is made to report is logged to the console on purpose, so it is not counted
 * as a browser error.
 *
 * @param page the puppeteer page
 * @param failures the failures recorded so far
 */
async function verifyInlineProgress(page, failures) {
    await cas.separator();
    const before = failures.length;
    const busy = await page.evaluate(async () => {
        const region = $("<div>", {id: "scenarioBusyRegion"}).appendTo("body");
        let request = null;
        const running = PalantirBusy.during({
            region: "#scenarioBusyRegion",
            label: "Looking up casuser",
            failure: "The sessions could not be read",
            request: () => {
                request = $.Deferred();
                const promise = request.promise();
                promise.abort = () => request.reject({statusText: "abort"});
                return promise;
            }
        });
        const again = await PalantirBusy.during({region: "#scenarioBusyRegion", label: "Again", failure: "Again", request: () => $.Deferred().resolve(1)});
        await new Promise((resolve) => setTimeout(resolve, 300));
        const line = region.prev(".palantir-busy");
        const shown = {
            busy: region.attr("aria-busy"),
            visible: !line.prop("hidden"),
            text: line.find(".palantir-busy__text").text(),
            popup: Swal.isVisible()
        };
        line.find(".palantir-busy__cancel").trigger("click");
        const cancelled = await running;
        const failed = await PalantirBusy.during({
            region: "#scenarioBusyRegion",
            label: "Looking up casuser",
            failure: "The sessions could not be read",
            showing: () => "the sessions of alice",
            request: () => $.Deferred().reject({status: 503, statusText: "Service Unavailable"})
        });
        const result = {
            again: again.answered, shown, cancelled: cancelled.answered, failed: failed.answered,
            error: line.hasClass("is-error") ? line.text() : "", busyAfter: region.attr("aria-busy") ?? null
        };
        line.remove();
        region.remove();
        return result;
    });
    failures.push(...failures.splice(before).filter((failure) => !failure.includes("The sessions could not be read")));
    await cas.log(`Inline progress: ${JSON.stringify(busy)}`);
    assert(busy.again === false && busy.shown.busy === "true" && busy.shown.visible && !busy.shown.popup);
    assert(busy.shown.text.startsWith("Looking up casuser") && busy.cancelled === false && busy.failed === false);
    assert(busy.error.includes("The sessions could not be read") && busy.error.includes("503") && busy.busyAfter === null);
    assert(busy.error.includes("Still showing the sessions of alice"), `A failure names what is still shown: ${busy.error}`);
    await cas.logg("A lookup shows its progress in the panel, can be cancelled, and reports a failure in place");

    const status = await page.evaluate(async () => {
        const panel = $("<div>", {id: "scenarioPollPanel"}).appendTo("body");
        let runs = 0;
        let fail = false;
        const run = PalantirPolling.every("scenario status", () => {
            runs++;
            return fail ? Promise.reject(new Error("down")) : Promise.resolve(true);
        }, {every: 60000, status: "#scenarioPollPanel"});
        const poll = PalantirPolling.polls.find((entry) => entry.name === "scenario status");
        const text = () => panel.find(".palantir-poll-status__text").text();
        const state = () => panel.find(".palantir-poll-status").attr("data-state");
        PalantirPolling.beat();
        const waiting = {state: state(), text: text()};
        panel.find(".palantir-poll-status__toggle").trigger("click");
        poll.last -= 60000;
        PalantirPolling.beat();
        const paused = {state: state(), text: text(), runs};
        panel.find(".palantir-poll-status__toggle").trigger("click");
        await new Promise((resolve) => setTimeout(resolve, 0));
        const resumed = runs;
        const live = {state: state(), text: text()};
        fail = true;
        await run();
        const failed = {state: state(), text: text()};
        PalantirPolling.polls = PalantirPolling.polls.filter((entry) => entry.name !== "scenario status");
        panel.remove();
        return {waiting, live, paused, resumed, failed};
    });
    await cas.log(`Poll status: ${JSON.stringify(status)}`);
    assert(status.waiting.state === "waiting" && status.waiting.text.startsWith("Waiting for the first read"));
    assert(status.live.state === "live" && status.live.text.startsWith("Updated just now"));
    assert(status.paused.state === "paused" && status.paused.runs === 0 && status.resumed === 1);
    assert(status.failed.state === "failed" && status.failed.text.startsWith("Refresh failed"));
    await cas.logg("A panel that reads itself again shows when it last read, can be paused, and shows a failed read");
}

async function waitForDashboard(page) {
    await page.waitForFunction(() => {
        const dashboard = document.querySelector("#dashboard");
        return dashboard !== null
            && !dashboard.classList.contains("d-none")
            && typeof CAS_FEATURES !== "undefined"
            && typeof PalantirScripts === "function";
    }, {timeout: 60000});
    const features = await page.evaluate(() => CAS_FEATURES.length);
    await cas.logg(`Dashboard ready with ${features} CAS features`);
    assert(features > 0);
}

/**
 * Open a tab and assert that activating it built everything that tab owns.
 *
 * This is the check that matters for on-demand initialization: the panel has to become visible, its
 * jQuery UI tab set has to become a real widget, and every data table the tab's initializer creates
 * has to exist. A tab whose rail entry is hidden is not enabled in this deployment and is skipped.
 *
 * @param page the puppeteer page
 * @param tab an entry of TABS
 * @returns {Promise<boolean>} true when the tab was present and verified
 */
async function verifyTab(page, tab) {
    const visible = await page.evaluate((button) => $(button).is(":visible"), tab.button);
    if (!visible) {
        await cas.logy(`Tab ${tab.label} is not enabled in this deployment; skipping`);
        return false;
    }

    await page.evaluate((button) => $(button).trigger("click"), tab.button);
    await page.waitForFunction((index) => {
        const panel = document.querySelector(`#attribute-tab-${index}`);
        return panel !== null && !panel.classList.contains("d-none");
    }, {timeout: 30000}, tab.index);

    await page.waitForFunction((entry) => {
        const tabsReady = entry.tabs === null || $(`#${entry.tabs}`).data("ui-tabs") !== undefined;
        return tabsReady && entry.tables
            .map((table) => typeof table === "string" ? {id: table} : table)
            .filter((table) => !table.requires || CasActuatorEndpoints[table.requires]())
            .every((table) => $.fn.dataTable.isDataTable(`#${table.id}`));
    }, {timeout: 60000}, tab);

    await cas.logg(`Tab ${tab.label} initialized`);
    return true;
}

/**
 * Walk every tab on the rail, then return to Applications.
 *
 * @param page the puppeteer page
 */
async function verifyTabs(page) {
    await cas.separator();
    let verified = 0;
    for (const tab of TABS) {
        if (await verifyTab(page, tab)) {
            verified += 1;
        }
    }
    await cas.logg(`Verified ${verified} dashboard tabs`);
    assert(verified >= 2);
    await page.evaluate(() => $("#applicationsTabButton").trigger("click"));
    await cas.screenshot(page);
}

/**
 * Assert the feature catalog draws a card per feature and that its search narrows the cards.
 *
 * Searching for one of the modules on screen must keep only cards that name it, and a query nothing
 * matches must leave no card and show the empty state.
 *
 * @param page the puppeteer page
 */
async function verifyFeatureCatalog(page) {
    if (!await page.evaluate(() => Boolean(CasActuatorEndpoints.casFeatures()))) {
        await cas.logy("Feature catalog endpoint is not available; skipping");
        return;
    }
    await page.evaluate(() => {
        $("#systemTabButton").trigger("click");
        $("#casfeaturestab").trigger("click");
    });
    await page.waitForFunction(() => $("#casFeaturesCatalog .palantir-feature-card").length > 0, {timeout: 30000});
    const total = await page.evaluate(() => $("#casFeaturesCatalog .palantir-feature-card").length);
    const module = await page.evaluate(() => $("#casFeaturesCatalog .palantir-feature-card__modules li").first().text().trim());
    await cas.logg(`Feature catalog shows ${total} features`);

    if (module) {
        await cas.type(page, "#casFeaturesSearch", module);
        const matches = await page.evaluate((query) => $("#casFeaturesCatalog .palantir-feature-card").toArray()
            .map((card) => card.textContent.toLowerCase().includes(query.toLowerCase())), module);
        await cas.logg(`Searching for ${module} keeps ${matches.length} of ${total} features`);
        assert(matches.length > 0 && matches.length <= total && matches.every(Boolean));
    }

    await cas.type(page, "#casFeaturesSearch", "no-such-feature-or-module");
    assert(await page.evaluate(() => $("#casFeaturesCatalog .palantir-feature-card").length === 0
        && $("#casFeaturesEmpty").is(":visible")));
    await page.evaluate(() => $("#casFeaturesSearch").val("").trigger("input"));
    assert(await page.evaluate((count) => $("#casFeaturesCatalog .palantir-feature-card").length === count, total));
    await page.evaluate(() => $("#applicationsTabButton").trigger("click"));
}

/**
 * Assert the applications tab loaded and drew the service registry, and that its toolbar works.
 *
 * The row count is reported rather than asserted: the registry this scenario starts from is not
 * fixed, and only a table that never became a DataTable is a fault. The editor and wizard entries
 * live inside the New menu rather than the toolbar, so the menu is opened to reach them.
 *
 * @param page the puppeteer page
 */
async function verifyHome(page) {
    await cas.separator();
    await page.waitForFunction(() => currentActiveTab === Tabs.HOME.index
        && $("#homeGrid > [data-home-widget='status']").length === 1, {timeout: 30000});
    const home = await page.evaluate(() => ({
        widgets: $("#homeGrid > [data-home-widget]").map((index, element) => element.dataset.homeWidget).get(),
        status: $("#homeGrid .palantir-home__status-title").text(),
        version: PalantirHome.summary.sections.server.version
    }));
    await cas.logg(`Home opens first with ${home.widgets.join(", ")}; ${home.status}; CAS ${home.version}`);
    assert(home.widgets.includes("health"));
    assert(home.widgets.includes("resources"));
    assert(home.widgets.includes("endpoints"));
    await page.waitForFunction(() => Chart.getChart(document.getElementById("homeHealthChart")) !== undefined, {timeout: 10000});
    const slowest = await page.evaluate(() => $("#homeGrid [data-home-widget='endpoints'] tbody tr").length);
    await cas.logg(`Slowest endpoints listed on Home: ${slowest}`);

    await page.click("#homeGrid [data-home-for='resources'][data-home-action='hide']");
    await page.waitForFunction(() => $("#homeGrid > [data-home-widget='resources']").length === 0
        && JSON.parse(localStorage.getItem("PalantirHomeLayout")).hidden.includes("resources"), {timeout: 10000});
    await page.click("#homeCustomize");
    await page.waitForSelector("#homeCustomizeMenu [data-home-action='show'][data-home-for='resources']", {visible: true, timeout: 10000});
    await page.click("#homeCustomizeMenu [data-home-action='show'][data-home-for='resources']");
    await page.waitForFunction(() => $("#homeGrid > [data-home-widget='resources']").length === 1, {timeout: 10000});
    await cas.logg("A Home card can be hidden and shown again");

    await page.click("#homeGrid [data-home-for='resources'][data-home-action='earlier']");
    await page.waitForFunction(() => {
        const order = $("#homeGrid > [data-home-widget]").map((index, element) => element.dataset.homeWidget).get();
        const stored = JSON.parse(localStorage.getItem("PalantirHomeLayout")).order;
        return order.indexOf("resources") < order.indexOf("health") && stored.indexOf("resources") < stored.indexOf("health");
    }, {timeout: 10000});
    const before = await page.evaluate(() => ({
        order: $("#homeGrid > [data-home-widget]").map((index, element) => element.dataset.homeWidget).get(),
        layout: localStorage.getItem("PalantirHomeLayout"),
        title: $("#homeGrid > [data-home-widget='health'] h3")[0].getBoundingClientRect().height,
        ticks: PalantirHome.healthChart?.scales?.y?.options?.ticks?.font?.size ?? null
    }));
    await page.click("#homeGrid [data-home-for='health'][data-home-action='spotlight']");
    await page.waitForFunction(() => $("#homeGrid").hasClass("is-spotlight")
        && $("#homeGrid > [data-home-widget]:visible").length === 1
        && $("#homeGrid > [data-home-widget='health']").is(":visible"), {timeout: 10000});
    const spotlit = await page.evaluate(() => {
        const card = $("#homeGrid > [data-home-widget='health']");
        return {
            width: Math.round(card.outerWidth()),
            grid: Math.round($("#homeGrid").width()),
            pressed: card.find("[data-home-action='spotlight']").attr("aria-pressed"),
            layout: localStorage.getItem("PalantirHomeLayout"),
            title: card.find("h3")[0].getBoundingClientRect().height,
            ticks: PalantirHome.healthChart?.scales?.y?.options?.ticks?.font?.size ?? null,
            zoom: Number.parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--palantir-spotlight-zoom"))
        };
    });
    await cas.log(`Home card in the spotlight: ${JSON.stringify(spotlit)}`);
    assert(spotlit.pressed === "true" && spotlit.width >= spotlit.grid - 2 && spotlit.layout === before.layout);
    assert(spotlit.zoom <= 1 || spotlit.title > before.title * 1.1, `The card in the spotlight is magnified: ${before.title} to ${spotlit.title}`);
    assert(spotlit.zoom <= 1 || spotlit.ticks === null || spotlit.ticks > (before.ticks ?? 12));
    await cas.screenshot(page);
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => !$("#homeGrid").hasClass("is-spotlight"), {timeout: 10000});
    const restored = await page.evaluate(() => $("#homeGrid > [data-home-widget='health'] h3")[0].getBoundingClientRect().height);
    assert(Math.abs(restored - before.title) < 1, `The card is back to its size: ${restored} for ${before.title}`);
    await page.click("#homeGrid [data-home-for='health'][data-home-action='spotlight']");
    await page.waitForFunction(() => $("#homeGrid").hasClass("is-spotlight"), {timeout: 10000});
    await page.click("#homeGrid [data-home-for='health'][data-home-action='spotlight']");
    await page.waitForFunction((order) => !$("#homeGrid").hasClass("is-spotlight")
        && JSON.stringify($("#homeGrid > [data-home-widget]:visible").map((index, element) => element.dataset.homeWidget).get())
            === JSON.stringify(order), {timeout: 10000}, before.order);
    await cas.logg("A Home card can be put in the spotlight and taken out of it, with the layout as it was");

    await page.click("#homeCustomize");
    await page.click("#homeCustomizeMenu [data-home-action='reset']");
    await page.waitForFunction(() => localStorage.getItem("PalantirHomeLayout") === null
        && $("#homeGrid > [data-home-widget]").first().data("homeWidget") === "status", {timeout: 10000});

    assert(await page.$("#homeGrid .palantir-home__widget-head button:not(.palantir-home__title-link):not([data-home-action])") === null);
    await page.click("#homeGrid [data-home-widget='types'] h3 .palantir-home__title-link");
    await page.waitForFunction(() => currentActiveTab === Tabs.APPLICATIONS.index, {timeout: 30000});
}

async function verifyRegisteredServices(page) {
    await cas.separator();
    await page.waitForFunction(() => $.fn.dataTable.isDataTable("#applicationsTable"), {timeout: 30000});
    const count = await page.evaluate(() => $("#applicationsTable").DataTable().data().count());
    await cas.logg(`Applications table drew ${count} registered services`);

    for (const button of ["newService", "importService", "exportAll", "reloadAll"]) {
        await cas.assertVisibility(page, `#${button}`);
    }

    const views = await page.evaluate(() => ({
        cards: $("#applicationsCards .palantir-application-card").length,
        rows: $("#applicationsTable").DataTable().rows({search: "applied", page: "current"}).count()
    }));
    await cas.logg(`Card view shows ${views.cards} cards for ${views.rows} rows on the table's page`);
    assert(views.cards === views.rows);

    await page.waitForFunction(() => /every minute|^No /.test($("#topApplicationsChartStatus").text()), {timeout: 30000});
    const top = await page.evaluate(() => ({
        status: $("#topApplicationsChartStatus").text(),
        names: topApplicationsChart.data.labels,
        shown: $("#topApplicationsChart").is(":visible"),
        last: $("#applications-tab > *").filter(":visible").last().find("#topApplicationsChart").length === 1
    }));
    await cas.logg(`Top applications: ${top.status} ${top.names.join(", ")}; shown: ${top.shown}`);
    assert(top.shown === top.names.length > 0, "The top applications chart is shown only when it has data");
    assert(!top.shown || top.last, "The top applications chart is the last thing on the applications page");
    const openable = await page.$("#topApplicationsList [data-top-application]:not(.is-gone)");
    if (top.shown && openable !== null) {
        await openable.click();
        await page.waitForFunction(() => $("#applicationDetail").is(":visible") && /^#applications\/\d+$/.test(location.hash), {timeout: 30000});
        await cas.logg(`A top application opens on its own page: ${await page.evaluate(() => $("#applicationDetailName").text())}`);
        await page.click("#applicationDetailBack");
        await page.waitForFunction(() => $("#applicationDetail").is(":hidden"), {timeout: 15000});
    }
    await verifyApplicationTypeFilter(page);

    if (count > 0) {
        await page.waitForFunction(() => $("#servicesChartTitle").closest(".palantir-chart-card").is(":visible"), {timeout: 10000});
        await page.evaluate(() => $("[data-palantir-magnify=servicesChart]").trigger("click"));
        await page.waitForFunction(() => {
            const canvas = document.querySelector(".palantir-magnifier canvas");
            return canvas !== null && Chart.getChart(canvas) !== undefined && canvas.getBoundingClientRect().width > 400;
        }, {timeout: 10000});
        await cas.logg("The applications chart opens magnified");
        await page.evaluate(() => $(".palantir-magnifier").dialog("close"));
    }

    await cas.click(page, "#newService");
    await page.waitForFunction(() => $("#newServicePlain").is(":visible")
        && $("#newServiceWizard").is(":visible"), {timeout: 15000});
    await cas.logg("New application menu offers both the editor and the wizard");
}

/**
 * Choose a type in the applications type filter and check that the table and the cards keep only applications of
 * that type, as many as the filter counts, then show all of them again. The filter is hidden while the registry
 * holds a single type, which is only reported.
 *
 * @param page the puppeteer page
 */
async function verifyApplicationTypeFilter(page) {
    const filter = await page.evaluate(() => ({
        visible: $("#applicationsTypeFilter").is(":visible"),
        types: $("#applicationsTypeFilter button[data-application-type]").map(function () {
            return {type: String($(this).data("application-type")), count: Number($(this).find(".palantir-type-filter__count").text())};
        }).get()
    }));
    if (!filter.visible) {
        await cas.logg(`Type filter is hidden for ${filter.types.length - 1} application type(s)`);
        return;
    }
    const chosen = filter.types.find((entry) => entry.type !== "all");
    await cas.click(page, `#applicationsTypeFilter button[data-application-type="${chosen.type}"]`);
    await page.waitForFunction((type) => $(`#applicationsTypeFilter button[data-application-type="${type}"]`).attr("aria-pressed") === "true",
        {timeout: 10000}, chosen.type);
    const shown = await page.evaluate(() => ({
        rows: $("#applicationsTable").DataTable().rows({search: "applied"}).count(),
        badges: $("#applicationsCards .palantir-application-card .palantir-protocol-badge").map(function () {
            return [...this.classList].find((name) => name.startsWith("is-"));
        }).get()
    }));
    await cas.logg(`Type ${chosen.type} shows ${shown.rows} applications and ${shown.badges.length} cards`);
    assert(shown.rows === chosen.count);
    assert(shown.badges.every((badge) => badge === `is-${chosen.type}`));
    await cas.click(page, "#applicationsTypeFilter button[data-application-type=\"all\"]");
    await page.waitForFunction((total) => $("#applicationsTable").DataTable().rows({search: "applied"}).count() === total,
        {timeout: 10000}, filter.types.find((entry) => entry.type === "all").count);
    await cas.logg("Type filter shows all applications again");
}

/**
 * Switch the theme from the navigation bar and back, and check that each choice is applied and remembered.
 *
 * @param page the puppeteer page
 */
async function verifyTheme(page) {
    await cas.separator();
    const readTheme = () => page.evaluate(() => {
        const chart = Object.values(Chart.instances ?? {}).find((instance) => instance.scales?.y?.getLabelItems?.().length > 0);
        const label = chart?.scales.y.getLabelItems()[0];
        return {
            theme: document.documentElement.getAttribute("data-theme"),
            stored: localStorage.getItem("PalantirTheme"),
            label: label ? String(label.options?.color ?? label.color) : null,
            text: getComputedStyle(document.documentElement).getPropertyValue("--palantir-text-muted").trim()
        };
    });
    const initial = await readTheme();
    await cas.click(page, "#palantirThemeToggle");
    const switched = await readTheme();
    await cas.logg(`Theme switched from ${initial.theme} to ${switched.theme}`);
    assert(switched.theme !== initial.theme);
    assert(switched.stored === switched.theme);
    await cas.log(`Chart labels follow the theme at once: ${initial.label} to ${switched.label}`);
    assert(switched.label === null || switched.label === switched.text, `Chart labels are ${switched.label}, not ${switched.text}`);
    await cas.click(page, "#palantirThemeToggle");
    const restored = await readTheme();
    assert(restored.theme === initial.theme);
    assert(restored.stored === initial.theme);
}

/**
 * Open the settings dialog, which builds the actuator table the first time it is shown.
 *
 * @param page the puppeteer page
 */
async function verifySettingsDialog(page) {
    await cas.separator();
    await page.evaluate(() => activateDashboardTab(100));
    await page.waitForFunction(() => $("#palantirSettingsDialog").hasClass("ui-dialog-content")
        && $.fn.dataTable.isDataTable("#palantirActuatorsTable")
        && $("#palantirActuatorsTable").DataTable().data().count() > 0, {timeout: 30000});
    const endpoints = await page.evaluate(() => $("#palantirActuatorsTable").DataTable().data().count());
    await cas.logg(`Settings dialog lists ${endpoints} actuator endpoints`);

    await page.evaluate(() => sessionStorage.setItem("PalantirResetProbe", "kept"));
    await cas.click(page, "#resetPalantirPreferences");
    await page.waitForFunction(() => $(".swal2-title").text() === "Reset All Preferences?", {timeout: 10000});
    await page.click(".swal2-cancel");
    await page.waitForFunction(() => !Swal.isVisible(), {timeout: 10000});
    const kept = await page.evaluate(() => sessionStorage.getItem("PalantirResetProbe"));
    await cas.logg(`Declining to reset the preferences keeps them: ${kept}`);
    assert(kept === "kept");
    await page.evaluate(() => sessionStorage.removeItem("PalantirResetProbe"));
    await page.evaluate(() => $("#palantirSettingsDialog").dialog("close"));
}

/**
 * Check that only the scripts every page uses come with the dashboard, and that each page's scripts, with the editor,
 * the diff library and the application wizard, are fetched when first needed, the bundles a bundle needs first, with
 * the editor in its minified build.
 *
 * @param page the puppeteer page
 */
async function verifyScriptsOnFirstUse(page) {
    await cas.separator();
    const state = await page.evaluate(async () => {
        const bundled = Object.values(PalantirDashboardConfiguration.all().scripts).flat()
            .map((url) => new URL(url, location.href).pathname);
        const deferred = $("script[defer]").toArray().map((script) => new URL(script.src, location.href).pathname)
            .filter((src) => /\/js\/palantir/.test(src));
        const throttlesBefore = PalantirScripts.loading.has("throttles") ? "loaded" : typeof initializeThrottlesOperations;
        await PalantirScripts.load("throttles", "applications", "system");
        return {
            deferred: deferred.length,
            bundledAndDeferred: deferred.filter((src) => bundled.includes(src)),
            ace: typeof ace,
            diff: typeof Diff,
            usersOrder: PalantirScripts.withNeeds(["users"]),
            applicationsOrder: PalantirScripts.withNeeds(["applications"]),
            throttlesBefore,
            throttlesAfter: typeof initializeThrottlesOperations,
            wizard: typeof openRegisteredServiceWizardDialog,
            wizardParts: [typeof createInputField, typeof createRegisteredServiceAttributeReleasePolicy,
                typeof createRegisteredServiceAccessStrategy, typeof createRegisteredServiceExpirationPolicy,
                typeof populateWizardFromServiceDefinition, typeof PalantirWizardSuggestions, typeof showSamlMetadataManager],
            systemParts: [typeof calculateCvssScore, typeof normalizeHttpExchange, typeof formatMemoryBytes,
                typeof PalantirStartupTimeline, typeof PalantirModules, typeof PalantirMetrics],
            minified: $("script[src*='ace-builds']").toArray().every((script) => script.src.includes("/src-min-noconflict/"))
        };
    });
    await cas.log(`Scripts fetched on first use: ${JSON.stringify(state)}`);
    assert(state.deferred === 12 && state.bundledAndDeferred.length === 0, `Only the shared scripts come with the page: ${JSON.stringify(state)}`);
    assert(state.throttlesBefore !== "function" && state.throttlesAfter === "function");
    assert(JSON.stringify(state.usersOrder) === JSON.stringify(["ace", "fields", "access", "users"]), `Users needs ${state.usersOrder}`);
    assert(JSON.stringify(state.applicationsOrder) === JSON.stringify(["ace", "diff", "fields", "protocols", "applications"]),
        `Applications needs ${state.applicationsOrder}`);
    assert(state.ace === "object" && state.diff === "object" && state.wizard === "function" && state.minified);
    assert(state.wizardParts.every((part) => part === "function") && state.systemParts.every((part) => part === "function"),
        `Every part of the wizard and the System page is loaded: ${JSON.stringify(state)}`);
    await cas.logg("Each page's scripts, the editor, the diff library and the wizard are fetched on first use");
}

/**
 * The authentication handlers show as cards, one per handler on the table's current page, with the table itself out
 * of sight; searching narrows the cards.
 *
 * @param page the puppeteer page
 */
async function verifyAuthenticationHandlerCards(page) {
    await cas.separator();
    if (!await page.evaluate(() => Boolean(CasActuatorEndpoints.authenticationHandlers()))) {
        await cas.logy("The authentication handlers endpoint is not available; skipping");
        return;
    }
    await page.evaluate(async () => {
        $("#authenticationTabButton").trigger("click");
        await initializeDashboardTab(Tabs.AUTHENTICATION);
    });
    await page.waitForFunction(() => $("#authenticationHandlersCards .palantir-record-card").length > 0, {timeout: 30000});
    const shown = await page.evaluate(() => ({
        cards: $("#authenticationHandlersCards .palantir-record-card").length,
        rows: $("#authenticationHandlersTable").DataTable().rows({page: "current", search: "applied"}).count(),
        tableVisible: $("#authenticationHandlersTable").is(":visible"),
        first: $("#authenticationHandlersCards .palantir-record-card h4").first().text()
    }));
    await cas.log(`Authentication handlers as cards: ${JSON.stringify(shown)}`);
    assert(shown.cards === shown.rows && !shown.tableVisible);
    const narrowed = await page.evaluate((name) => {
        $("#authenticationHandlersTable").DataTable().search(name).draw();
        const count = $("#authenticationHandlersCards .palantir-record-card").length;
        $("#authenticationHandlersTable").DataTable().search("").draw();
        return count;
    }, shown.first);
    assert(narrowed >= 1 && narrowed <= shown.cards);
    await cas.logg("Authentication handlers show as cards that follow the table's search");
}

/**
 * Type property names in the new configuration property dialog and press Enter: the name typed is taken as it is,
 * even when the suggestions hold longer names that start with it, and a name that is suggested exactly is taken too.
 *
 * @param page the puppeteer page
 */
async function verifyPropertyNameEntry(page) {
    await cas.separator();
    await page.evaluate(async () => {
        $("#configurationTabButton").trigger("click");
        await initializeDashboardTab(Tabs.CONFIGURATION);
        openNewConfigurationPropertyDialog({});
    });
    await page.waitForFunction(() => $("#newConfigurationDialog").dialog("isOpen"), {timeout: 10000});
    for (const name of ["cas.server", "cas.server.name", "custom.example.setting"]) {
        await page.evaluate(() => {
            const select = $("#newConfigPropertyName")[0].tomselect;
            select.clear(true);
            select.focus();
        });
        await page.keyboard.type(name);
        await cas.sleep(500);
        await page.keyboard.press("Enter");
        await cas.sleep(500);
        const chosen = await page.evaluate(() => $("#newConfigPropertyName")[0].tomselect.getValue());
        await cas.log(`Typing ${name} and pressing Enter chooses ${chosen}`);
        assert(chosen === name);
    }
    await cas.logg("The property name typed is the one chosen when Enter is pressed");
    await page.evaluate(() => $("#newConfigurationDialog").dialog("close"));
}

/**
 * Turn zen mode on with Shift+Z from the Applications page, check that it hides the header, navigation and footer while
 * the page shortcuts still work, then leave it again.
 *
 * @param page the puppeteer page
 */
async function verifyZenMode(page) {
    await page.evaluate(() => {
        document.activeElement?.blur();
        $(`nav.sidebar-navigation ul li[data-tab-index=${Tabs.APPLICATIONS.index}]`).trigger("click");
    });
    await page.waitForFunction(() => currentActiveTab === Tabs.APPLICATIONS.index, {timeout: 10000});
    await page.evaluate(async () => {
        await initializeDashboardTab(Tabs.APPLICATIONS);
        await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    });
    const focus = await page.evaluate(() => {
        const expected = PalantirPanelFocus.field(`#attribute-tab-${Tabs.APPLICATIONS.index}`)[0];
        return {expected: expected ? expected.id || expected.className : null, focused: expected ? document.activeElement === expected : null};
    });
    await cas.log(`Opening the Applications page gives focus to ${JSON.stringify(focus)}`);
    if (focus.expected !== null) {
        assert(focus.focused);
        await page.keyboard.press("Escape");
        await page.waitForFunction(() => document.activeElement === document.body || document.activeElement === null, {timeout: 10000});
        await cas.logg("Opening a page puts the cursor in its first field, and Escape leaves it so the shortcuts work again");
    }
    await page.keyboard.down("Shift");
    await page.keyboard.press("KeyZ");
    await page.keyboard.up("Shift");
    await page.waitForFunction(() => document.documentElement.hasAttribute("data-palantir-zen")
        && !$("#app-bar").is(":visible") && localStorage.getItem("PalantirZenMode") === "true", {timeout: 10000});
    await page.keyboard.press("s");
    await page.waitForFunction(() => currentActiveTab === Tabs.SYSTEM.index, {timeout: 10000});
    await cas.logg("Zen mode hides the header, navigation and footer, and the page shortcuts still work");
    await page.click("#palantirZenExit");
    await page.waitForFunction(() => !document.documentElement.hasAttribute("data-palantir-zen")
        && $("#app-bar").is(":visible") && localStorage.getItem("PalantirZenMode") === null, {timeout: 10000});
}

/**
 * The multifactor providers page lists every provider CAS registers, ranked, and shows the selected one with its key
 * facts and its settings, each once and with its source; Duo Security says whether Duo answers, from the Duo ping
 * endpoint, and the filter narrows both the list and the settings.
 *
 * @param page the puppeteer page
 */
async function verifyMfaProviders(page) {
    await cas.separator();
    const expected = await page.evaluate(() => Object.keys(CasDiscoveryProfile.multifactorAuthenticationProviders()));
    if (expected.length === 0) {
        await cas.logy("No multifactor provider is registered; skipping");
        return;
    }
    await page.evaluate(() => {
        $(`nav.sidebar-navigation ul li[data-tab-index=${Tabs.MFA.index}]`).trigger("click");
        $("#mfaProvidersTab").trigger("click");
    });
    await page.waitForFunction((count) => $("#mfaProvidersList [data-mfa-provider-id]").length === count
        && $("#mfaProviderDetail .palantir-mfa-providers__fact").length > 0
        && !$("#mfaProvidersList .palantir-mfa-providers__chip").toArray().some((chip) => /…$/.test(chip.textContent.trim())),
    {timeout: 60000}, expected.length);
    const listed = await page.evaluate(() => $("#mfaProvidersList [data-mfa-provider-id]").toArray()
        .map((item) => `${item.dataset.mfaProviderId}: ${$(item).find(".palantir-mfa-providers__chip").text().trim()}`));
    await cas.logg(`MFA providers: ${listed.join(" | ")}`);

    const duo = expected.find((id) => id.includes("duo"));
    if (duo && await page.evaluate(() => Boolean(CasActuatorEndpoints.duoPing()))) {
        await page.click(`[data-mfa-provider-id="${duo}"]`);
        await page.waitForFunction(() => $("#mfaProviderDetail [data-mfa-provider-action=ping]").length === 1, {timeout: 10000});
        const status = await page.evaluate(() => $("#mfaProviderDetail .palantir-mfa-providers__title .palantir-mfa-providers__chip").text().trim());
        await cas.logg(`${duo}: ${status}`);
        assert(/^(Reachable · \d+ ms|Unreachable|Not Checked)$/.test(status));
        const settings = await page.evaluate(() => $("#mfaProviderSettingsTable").DataTable().rows().data().toArray()
            .map((entry) => entry.name));
        assert(settings.length > 0 && settings.every((name) => name.startsWith("cas.authn.mfa.duo[")));
        assert(new Set(settings).size === settings.length);
        const hidden = await page.evaluate(() => {
            const entry = $("#mfaProviderSettingsTable").DataTable().rows().data().toArray().find((row) => /secret-key/.test(row.name));
            return entry ? $(entry.value).text().trim() : "";
        });
        assert(hidden === "" || hidden === "••••••", `A Duo secret is shown: ${hidden}`);

        if (await page.evaluate(() => Boolean(CasActuatorEndpoints.duoAdmin() && CasActuatorEndpoints.duoAccountStatus()))) {
            await page.type("#mfaDuoUsername", "duocode");
            await page.click(".palantir-mfa-duo__lookup button[type=submit]");
            await page.waitForFunction(() => $(".palantir-mfa-duo .palantir-mfa-duo__status").length === 1
                || $(".palantir-mfa-duo .palantir-mfa-duo__note.is-alert").length > 0, {timeout: 30000});
            const account = await page.evaluate(() => ({
                signIn: $(".palantir-mfa-duo__status .palantir-mfa-providers__chip").text().trim(),
                facts: $(".palantir-mfa-duo .palantir-mfa-providers__fact small").toArray().map((label) => label.textContent),
                actions: $(".palantir-mfa-duo__actions [data-mfa-provider-action]").toArray().map((button) => button.dataset.mfaProviderAction),
                note: $(".palantir-mfa-duo .palantir-mfa-duo__note").text().trim()
            }));
            await cas.logg(`Duo account of duocode: ${JSON.stringify(account)}`);
            assert(account.signIn.length > 0, `Duo did not report how duocode signs in: ${account.note}`);
            assert(account.facts.includes("Account") && account.facts.includes("Last Login"));
            assert(account.actions.includes("duo-bypass") && account.actions.includes("duo-edit"));
            await page.click(".palantir-mfa-duo__actions [data-mfa-provider-action=duo-edit]");
            await page.waitForFunction(() => $(".palantir-mfa-duo__edit select[name=status]").length === 1, {timeout: 10000});
            const status = await page.evaluate(() => $(".palantir-mfa-duo__edit select[name=status]").val());
            assert(["AUTH", "ALLOW", "DENY"].includes(status));
            await page.click(".palantir-mfa-duo__edit [data-mfa-provider-action=duo-cancel]");
            await page.waitForFunction(() => $(".palantir-mfa-duo__edit").length === 0, {timeout: 10000});
        }
    }

    await page.evaluate(() => $("#mfaProvidersFilter").val("no provider has this setting").trigger("input"));
    await page.waitForFunction(() => $("#mfaProvidersList [data-mfa-provider-id]").length === 0, {timeout: 10000});
    await page.evaluate(() => $("#mfaProvidersFilter").val("").trigger("input"));
    await page.waitForFunction((count) => $("#mfaProvidersList [data-mfa-provider-id]").length === count, {timeout: 10000}, expected.length);
    await cas.logg("Filtering providers and settings narrows the list and brings it back");
}

/**
 * Open the keyboard shortcuts overlay with ? and close it with Escape.
 *
 * @param page the puppeteer page
 */
async function verifyShortcutsOverlay(page) {
    await cas.separator();
    await page.evaluate(() => document.activeElement?.blur());
    await page.keyboard.down("Shift");
    await page.keyboard.press("Slash");
    await page.keyboard.up("Shift");
    await page.waitForFunction(() => $("#palantirShortcutsDialog").dialog("instance") !== undefined
        && $("#palantirShortcutsDialog").dialog("isOpen"), {timeout: 10000});
    const groups = await page.evaluate(() => $("#palantirShortcutsDialog .palantir-shortcuts__group h4").toArray().map((heading) => heading.textContent));
    await cas.logg(`Keyboard shortcuts: ${groups.join(", ")}`);
    assert(groups.includes("Pages") && groups.includes("Anywhere"));
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => !$("#palantirShortcutsDialog").dialog("isOpen"), {timeout: 10000});
}

(async () => {
    const browser = await cas.newBrowser(cas.browserOptions());
    const page = await cas.newPage(browser);
    await cas.gotoLogout(page);
    
    const failures = trackFailures(page);

    await cas.goto(page, DASHBOARD_URL);
    if (await cas.isVisible(page, "#username")) {
        const login = await cas.loginWith(page, "casadmin", "password");
        await cas.sleep(1000);
        await cas.log(`${login.status()} ${login.statusText()}`);
        assert(login.status() === 200);
    }
    await cas.screenshot(page);

    await page.evaluate(() => window.localStorage.clear());
    const response = await cas.goto(page, DASHBOARD_URL);
    await cas.log(`${response.status()} ${response.statusText()}`);
    assert(response.ok());

    await waitForDashboard(page);
    await verifySessionWritesCarryToken(page, failures);
    await verifyPollsDoNotPileUp(page);
    await verifyInlineProgress(page, failures);
    await verifyScriptsOnFirstUse(page);
    await verifyHome(page);
    await verifyRegisteredServices(page);
    await verifyTheme(page);
    await verifyTabs(page);
    await verifyLinks(page);
    await verifyFeatureCatalog(page);
    await verifyPropertyNameEntry(page);
    await verifyAuthenticationHandlerCards(page);
    await verifySettingsDialog(page);
    await verifyZenMode(page);
    await verifyShortcutsOverlay(page);
    await verifyMfaProviders(page);

    if (failures.length > 0) {
        await cas.logr(`Browser reported ${failures.length} error(s):`);
        for (const failure of failures) {
            await cas.logr(`  ${failure}`);
        }
    }
    assert(failures.length === 0, `Browser errors: ${failures.join(" | ")}`);
    await cas.logg("Palantir dashboard verified with no browser errors");

    await cas.removeDirectoryOrFile(path.join(__dirname, "/saml-md"));
    await cas.closeBrowser(browser);
})();
