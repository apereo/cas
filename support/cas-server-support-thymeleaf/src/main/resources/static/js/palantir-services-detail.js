/* The detail page of one application: what it is, who may use it, and what happened to it lately. */

/**
 * One application on its own page, where every link to an application lands: its protocol, name and state, its
 * definition, who may use it and how, how many signed in to it lately and its latest versions, with the actions of its
 * card. The list of applications stays behind it, and the breadcrumb, the rail or a link to the page brings it back.
 * What the page shows comes from the applications already read; the sign-ins and the versions are read when it opens.
 */
class PalantirApplicationDetail {
    static serviceId = null;

    static listed = null;

    static sequence = 0;

    static ACTIONS = [
        {key: "accessCheck", label: "Check Access", icon: "mdi-shield-account-outline", write: "serviceAccess",
            applies: () => Boolean(CasActuatorEndpoints.serviceAccess())},
        {key: "history", label: "Change History", icon: "mdi-history",
            applies: () => Boolean(CasActuatorEndpoints.entityHistory())},
        {key: "samlMetadataHealth", label: "Metadata Health", icon: "mdi-heart-pulse",
            applies: service => PalantirSamlMetadataHealth.applies(service)},
        {key: "copyLink", label: "Copy Link", icon: "mdi-link-variant", applies: () => true},
        {key: "editPlain", label: "JSON", icon: "mdi-code-json", applies: () => true},
        {key: "editWizard", label: "Edit", icon: "mdi-pencil", applies: () => true, primary: true}
    ];

    static shown() {
        return PalantirApplicationDetail.serviceId !== null;
    }

    /**
     * Show an application on its page, in place of the list.
     *
     * @param serviceId the id of the application, which the applications read already hold
     * @param definition its definition as just read from the server, if it was, which is newer than the list's
     */
    static open(serviceId, definition = null) {
        const id = String(serviceId);
        const listed = registeredServicesById.get(id);
        const service = definition ?? listed;
        if (!service) {
            return;
        }
        const sequence = ++PalantirApplicationDetail.sequence;
        PalantirApplicationDetail.serviceId = id;
        PalantirApplicationDetail.render(service);
        PalantirApplicationDetail.listed = listed;
        $(`#attribute-tab-${Tabs.APPLICATIONS.index}`).addClass("is-showing-detail");
        $("#applicationDetail").prop("hidden", false);
        $("#applicationDetailName").trigger("focus");
        $("#applicationDetailActivity").prop("hidden", !CasActuatorEndpoints.auditLog() && !CasActuatorEndpoints.entityHistory());
        PalantirApplicationDetail.countSignIns(id, sequence);
        PalantirApplicationDetail.readChanges(id, sequence);
    }

    /**
     * Show the list of applications again.
     */
    static close() {
        PalantirApplicationDetail.serviceId = null;
        PalantirApplicationDetail.listed = null;
        PalantirApplicationDetail.sequence++;
        $(`#attribute-tab-${Tabs.APPLICATIONS.index}`).removeClass("is-showing-detail");
        $("#applicationDetail").prop("hidden", true);
    }

    /**
     * Show the application again once the applications were read again, such as after it was saved, or the list when
     * it no longer exists. A redraw of the list that did not read them again leaves the page as it is, so a definition
     * read for the page itself is not replaced by the older one of the list.
     */
    static refresh() {
        if (!PalantirApplicationDetail.shown()) {
            return;
        }
        const service = registeredServicesById.get(PalantirApplicationDetail.serviceId);
        if (service === PalantirApplicationDetail.listed) {
            return;
        }
        PalantirApplicationDetail.listed = service;
        if (service) {
            PalantirApplicationDetail.render(service);
        } else {
            PalantirApplicationDetail.close();
            PalantirLinks.shown(Tabs.APPLICATIONS);
        }
    }

    /**
     * Draw what the page shows of an application.
     *
     * @param service the application
     */
    static render(service) {
        const id = String(service.id);
        const protocol = applicationProtocolOf(service["@class"]);
        const disabled = PalantirApplicationAccess.isDisabled(service.accessStrategy);
        const singleSignOn = PalantirApplicationAccess.singleSignOn(service.accessStrategy);
        $("#applicationDetailCrumb").text(service.name ?? `Application ${id}`);
        $("#applicationDetailBadge").attr("class", `palantir-protocol-badge is-${protocol.key}`)
            .attr("title", service["@class"] ?? "").text(protocol.short);
        $("#applicationDetailName").text(service.name ?? `Application ${id}`);
        $("#applicationDetailState").empty().append(
            $("<span>", {class: `palantir-status-tag ${disabled ? "is-disabled" : "is-enabled"}`, text: disabled ? "Disabled" : "Enabled"}),
            $("<span>", {class: "palantir-tag", text: singleSignOn === null ? "Single Sign-On Decided by Script"
                : singleSignOn ? "Single Sign-On Allowed" : "Single Sign-On Off"}));
        $("#applicationDetailSummary").text([protocol.label, `ID ${id}`,
            service.evaluationOrder === undefined || service.evaluationOrder === null ? null : `Evaluation Order ${service.evaluationOrder}`]
            .filter(Boolean).join(" · "));
        $("#applicationDetailActions").empty().append(PalantirApplicationDetail.ACTIONS
            .filter(action => action.applies(service))
            .map(action => $("<button>", {
                type: "button",
                class: `palantir-button${action.primary ? " is-primary" : ""}`,
                "data-application-detail-action": action.key,
                ...(action.write ? {"data-palantir-write": action.write} : {})
            }).append($("<i>", {class: `mdi ${action.icon}`, "aria-hidden": "true"}), action.label)));
        PalantirApplicationDetail.renderFacts("#applicationDetailDefinition", PalantirApplicationDetail.definition(service));
        PalantirApplicationDetail.renderAccess(service, disabled, singleSignOn);
    }

    /**
     * What the definition says about the application, as label and value pairs, leaving out what it does not set.
     *
     * @param service the application
     * @returns {Array<{label: string, value: string, code: boolean}>} the facts
     */
    static definition(service) {
        const contacts = (PalantirApplicationDetail.entries(service.contacts) ?? [])
            .map(contact => [contact?.name, contact?.email].filter(Boolean).join(" · "))
            .filter(Boolean);
        return [
            {label: "Service Pattern", value: service.serviceId, code: true},
            {label: "Description", value: describePalantirDescription(service.description)},
            {label: "Client ID", value: service.clientId, code: true},
            {label: "Metadata", value: service.metadataLocation, code: true},
            {label: "Theme", value: service.theme},
            {label: "Logout", value: service.logoutType ? camelcaseToTitleCase(String(service.logoutType).toLowerCase()
                .replace(/_(\w)/g, (_, letter) => letter.toUpperCase())) : null},
            {label: "Information URL", value: service.informationUrl, code: true},
            {label: "Privacy URL", value: service.privacyUrl, code: true},
            {label: "Contacts", value: contacts.join(", ")}
        ].filter(fact => fact.value !== undefined && fact.value !== null && String(fact.value).trim() !== "");
    }

    static renderFacts(selector, facts) {
        $(selector).empty().append(facts.flatMap(fact => [
            $("<dt>", {text: fact.label}),
            $("<dd>").append(fact.code ? $("<code>", {text: String(fact.value)}) : document.createTextNode(String(fact.value)))
        ]));
    }

    /**
     * Who may use the application and how, as its definition says: whether it is enabled and takes part in single
     * sign-on, the attributes it requires, its multifactor providers and the attributes it is given.
     *
     * @param service the application
     * @param disabled whether it is disabled
     * @param singleSignOn whether it takes part in single sign-on, or null when a script decides
     */
    static renderAccess(service, disabled, singleSignOn) {
        const strategy = service.accessStrategy ?? {};
        const lines = [disabled ? "Disabled: nobody can use it." : singleSignOn === null
            ? "Enabled; a script decides whether it takes part in single sign-on."
            : singleSignOn ? "Enabled, and takes part in single sign-on." : "Enabled, but every sign-in asks for credentials again."];
        const kind = PalantirApplicationDetail.policyName(strategy["@class"], "RegisteredServiceAccessStrategy");
        if (kind && kind !== "Default") {
            lines.push(`Access decided by the ${kind} strategy.`);
        }
        const required = Object.entries(strategy.requiredAttributes ?? {})
            .filter(([name]) => name !== "@class")
            .map(([name, values]) => `${name} is ${(PalantirApplicationDetail.entries(values) ?? []).join(" or ") || "present"}`);
        if (required.length > 0) {
            lines.push(`Requires ${required.join("; ")}.`);
        }
        const providers = PalantirApplicationDetail.entries(service.multifactorPolicy?.multifactorAuthenticationProviders) ?? [];
        if (providers.length > 0) {
            lines.push(`Multifactor authentication with ${providers.join(", ")}.`);
        }
        const release = service.attributeReleasePolicy;
        if (release) {
            const allowed = PalantirApplicationDetail.attributeNames(release.allowedAttributes);
            const policy = PalantirApplicationDetail.policyName(release["@class"], "AttributeReleasePolicy");
            lines.push(allowed.length > 0 ? `Receives ${allowed.join(", ")}.` : `Attributes released by the ${policy} policy.`);
        }
        $("#applicationDetailAccess").empty().append(lines.map(line => $("<li>", {text: line})));
    }

    /**
     * The values of a list or a set as CAS writes it, with or without the name of its class first.
     *
     * @param value the list, such as <code>["java.util.HashSet", ["staff"]]</code> or <code>["staff"]</code>
     * @returns {Array|null} the values, or null when it is not a list
     */
    static entries(value) {
        if (!Array.isArray(value)) {
            return value === undefined || value === null ? null : [value];
        }
        return value.length === 2 && typeof value[0] === "string" && Array.isArray(value[1]) ? value[1] : value;
    }

    /**
     * The attributes a release policy names: a list of names, or a map of names to the names they are released as.
     *
     * @param value the list or the map
     * @returns {string[]} each name, with the name it is released as when it is renamed
     */
    static attributeNames(value) {
        if (value !== null && typeof value === "object" && !Array.isArray(value)) {
            return Object.entries(value)
                .filter(([name]) => name !== "@class")
                .map(([name, mapped]) => {
                    const names = (PalantirApplicationDetail.entries(mapped) ?? []).filter(entry => typeof entry === "string" && entry !== name);
                    return names.length > 0 ? `${name} as ${names.join(", ")}` : name;
                });
        }
        return (PalantirApplicationDetail.entries(value) ?? []).filter(entry => typeof entry === "string");
    }

    /**
     * A readable name for a policy class, such as "Return Allowed" for ReturnAllowedAttributeReleasePolicy.
     *
     * @param className the class of the policy
     * @param suffix what every class of that kind ends with
     * @returns {string} the name, or an empty string
     */
    static policyName(className, suffix) {
        const name = getLastWord(String(className ?? "")).replace(suffix, "");
        return name ? camelcaseToTitleCase(name) : "";
    }

    /**
     * Count the sign-ins to the application over the last 2 hours, from the same summary the Top Applications chart
     * reads, which the server keeps for a minute and counts for every application. The count is left out when the
     * audit storage cannot count.
     *
     * @param id the id of the application
     * @param sequence the page shown, so an answer for another one is dropped
     */
    static async countSignIns(id, sequence) {
        const tile = $("#applicationDetailSignIns");
        if (!CasActuatorEndpoints.auditLog()) {
            tile.prop("hidden", true);
            return;
        }
        tile.prop("hidden", false).removeAttr("title").find("strong").text("…");
        try {
            const response = await $.get(`${CasActuatorEndpoints.auditLog()}/summary`,
                {interval: "PT2H", actions: "AUTHENTICATION_SUCCESS", groupBy: "target"});
            if (sequence !== PalantirApplicationDetail.sequence) {
                return;
            }
            if (!response?.supported) {
                tile.prop("hidden", true);
                return;
            }
            const count = (response.counts ?? [])
                .filter(entry => entry.action === "AUTHENTICATION_SUCCESS" && String(entry.target) === id)
                .reduce((total, entry) => total + (Number(entry.count) || 0), 0);
            tile.find("strong").text(count.toLocaleString());
        } catch (xhr) {
            if (sequence === PalantirApplicationDetail.sequence) {
                tile.find("strong").text("—");
                tile.attr("title", "The sign-ins could not be counted just now.");
            }
        }
    }

    /**
     * List the application's latest versions from the service history: when, by whom, and which parts of the
     * definition each one changed.
     *
     * @param id the id of the application
     * @param sequence the page shown, so an answer for another one is dropped
     */
    static async readChanges(id, sequence) {
        const section = $("#applicationDetailChanges");
        const list = $("#applicationDetailChangeList");
        if (!CasActuatorEndpoints.entityHistory()) {
            section.prop("hidden", true);
            return;
        }
        section.prop("hidden", false);
        list.empty().append($("<li>", {class: "is-muted", text: "Reading the history…"}));
        try {
            const history = await $.ajax({
                url: `${CasActuatorEndpoints.entityHistory()}/registeredServices/${encodeURIComponent(id)}`,
                headers: {"Accept": "application/json"}
            });
            if (sequence !== PalantirApplicationDetail.sequence) {
                return;
            }
            const versions = Array.isArray(history) ? history : [];
            list.empty();
            if (versions.length === 0) {
                list.append($("<li>", {class: "is-muted", text: "No changes are recorded for this application."}));
                return;
            }
            versions.slice(0, 3).forEach((version, index) => {
                const previous = versions[index + 1];
                const parts = previous ? PalantirApplicationDetail.changed(previous.entity, version.entity) : [];
                const what = previous ? parts.length > 0 ? `changed ${parts.join(", ")}` : "saved it unchanged" : "created it";
                list.append($("<li>").append(
                    $("<strong>", {text: version.author || "CAS"}),
                    document.createTextNode(` ${what}`),
                    $("<span>", {class: "palantir-application-detail__when", text: PalantirServiceHistory.when(version.date)})));
            });
        } catch (xhr) {
            if (sequence === PalantirApplicationDetail.sequence) {
                list.empty().append($("<li>", {class: "is-muted", text: "The history could not be read just now."}));
            }
        }
    }

    /**
     * The parts of a definition that differ between two versions, by their names.
     *
     * @param before the earlier definition
     * @param after the later definition
     * @returns {string[]} the names of the parts that changed
     */
    static changed(before, after) {
        const earlier = before ?? {};
        const later = after ?? {};
        return [...new Set([...Object.keys(earlier), ...Object.keys(later)])]
            .filter(key => key !== "@class" && key !== "id")
            .filter(key => palantirStringifyJson(earlier[key] ?? null) !== palantirStringifyJson(later[key] ?? null))
            .map(key => camelcaseToTitleCase(key).toLowerCase());
    }

    /**
     * Wire the page: its breadcrumb and its actions, which do what the same actions of the application's card do.
     */
    static initialize() {
        $("#applicationDetailBack").off("click").on("click", () => {
            PalantirApplicationDetail.close();
            PalantirLinks.shown(Tabs.APPLICATIONS);
        });
        $("#applicationDetailActions").off("click").on("click", "[data-application-detail-action]", event => {
            const id = PalantirApplicationDetail.serviceId;
            const context = id === null ? null : applicationRowContext(id);
            if (context && applicationActionHandler) {
                applicationActionHandler(event.currentTarget.dataset.applicationDetailAction, context);
            }
        });
        $("#applicationDetailAllVersions").off("click").on("click", () => {
            if (PalantirApplicationDetail.serviceId !== null) {
                PalantirServiceHistory.open(PalantirApplicationDetail.serviceId);
            }
        });
    }
}
