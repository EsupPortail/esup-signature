if (typeof hljs !== "undefined") {
    hljs.highlightAll();
}

var detailedReport = document.getElementById("es-id-detailed-report");
var detailedReportButtons = document.getElementById("es-id-detailed-report-buttons");

if (detailedReport != null) {
    var detailedReportHeader = detailedReport.querySelector("#detailed-report-card > .card-header");
    if (detailedReportHeader != null && detailedReportButtons != null) {
        detailedReportHeader.appendChild(detailedReportButtons);
        detailedReportButtons.classList.add("inside-card-header");
        detailedReportButtons.addEventListener("click", function(event) {
            event.stopPropagation();
        });
    }

    // Le rapport détaillé est destiné à être lu : les explications sont donc
    // affichées directement à la place des anciennes infobulles.
    detailedReport.querySelectorAll(".constraint-text.d-none").forEach(function(element) {
        element.classList.remove("d-none");
    });
    detailedReport.querySelectorAll(".constraint-tooltip").forEach(function(element) {
        element.classList.add("d-none");
    });

    detailedReport.addEventListener("click", function(event) {
        var copyButton = event.target.closest(".id-copy");
        if (copyButton != null && detailedReport.contains(copyButton)) {
            event.stopPropagation();
            copyIdentifier(copyButton);
            return;
        }

        var detailLink = event.target.closest("a[href^='#']");
        if (detailLink == null || !detailedReport.contains(detailLink)) {
            return;
        }

        // La page possède <base href="/"> : sans interception, #id ouvre /#id.
        event.preventDefault();
        event.stopPropagation();
        displayDetailedReportTarget(detailLink.getAttribute("href").substring(1));
    });
}

document.querySelectorAll(".print-validation-result").forEach(function(button) {
    button.addEventListener("click", function(event) {
        event.stopPropagation();
        window.print();
    });
});

function displayDetailedReportTarget(targetId) {
    var target = document.getElementById(targetId);
    if (target == null || !detailedReport.contains(target)) {
        console.warn("Cible absente du rapport détaillé : " + targetId);
        return;
    }

    var collapsedParents = [];
    var parent = target.parentElement;
    while (parent != null && parent !== detailedReport) {
        if (parent.classList.contains("collapse") && !parent.classList.contains("show")) {
            collapsedParents.push(parent);
        }
        parent = parent.parentElement;
    }

    collapsedParents.reverse().forEach(function(collapsedParent) {
        if (typeof bootstrap !== "undefined" && bootstrap.Collapse != null) {
            bootstrap.Collapse.getOrCreateInstance(collapsedParent, {toggle: false}).show();
        } else {
            collapsedParent.classList.add("show");
        }
    });

    window.setTimeout(function() {
        target.scrollIntoView({behavior: "smooth", block: "center"});
    }, collapsedParents.length > 0 ? 250 : 0);
}

function copyIdentifier(copyButton) {
    var identifier = copyButton.dataset.id;
    if (identifier == null) {
        return;
    }

    if (navigator.clipboard != null && window.isSecureContext) {
        navigator.clipboard.writeText(identifier).catch(function() {
            copyIdentifierWithTemporaryInput(identifier);
        });
        return;
    }

    copyIdentifierWithTemporaryInput(identifier);
}

function copyIdentifierWithTemporaryInput(identifier) {
    var temporaryInput = document.createElement("textarea");
    temporaryInput.value = identifier;
    temporaryInput.style.position = "fixed";
    temporaryInput.style.opacity = "0";
    document.body.appendChild(temporaryInput);
    temporaryInput.select();
    document.execCommand("copy");
    temporaryInput.remove();
}

var mySVG = document.getElementById("es-id-svg-diag-data");
var svgWidth = 800;
var svgHeight = 150;
var padding = 40;
var representation = null;
var svgInitialized = false;
var selectVisual = document.getElementById("es-id-select-visualrepresentation");

if (mySVG != null) {
    mySVG.style.maxWidth = svgWidth + "px";
    mySVG.addEventListener("load", initializeSvgRepresentation);
    mySVG.addEventListener("error", showSvgError);

    // Un module est exécuté en différé : le SVG peut déjà être chargé à ce stade.
    initializeSvgRepresentation();
}

function initializeSvgRepresentation(loadEvent) {
    if (svgInitialized || mySVG == null) {
        return;
    }

    var svgDocument = mySVG.contentDocument;
    if (svgDocument == null || typeof svgDocument.initSVG !== "function") {
        if (loadEvent != null) {
            showSvgError();
        }
        return;
    }

    try {
        representation = svgDocument.initSVG(svgWidth, svgHeight, padding);
        svgInitialized = true;

        var svgElement = svgDocument.documentElement;
        svgElement.setAttribute("viewBox", "0 0 " + svgWidth + " " + svgHeight);

        var signatureIds = svgDocument.getSignatureIds();
        var evidenceRecordIds = svgDocument.getEvidenceRecordIds();
        var timestampIds = svgDocument.getTimestampIds();
        var certificateIds = svgDocument.getCertificateIds();

        initSelectOptions(signatureIds, "es-id-select-visualrepresentation-sigs", "signature", getSelectLabel("signatureLabel", "Signature"));
        initSelectOptions(evidenceRecordIds, "es-id-select-visualrepresentation-ers", "evidence-record", getSelectLabel("evidenceRecordLabel", "Dossier de preuves"));
        initSelectOptions(timestampIds, "es-id-select-visualrepresentation-tsts", "timestamp", getSelectLabel("timestampLabel", "Horodatage"));
        initSelectOptions(certificateIds, "es-id-select-visualrepresentation-chains", "certificate-chain", getSelectLabel("certificateChainLabel", "Chaîne de certificats"));

        if (!representation.isSignatureOrTimestampPresent()) {
            document.getElementById("es-id-svg-content").classList.add("d-none");
            document.getElementById("es-id-svg-empty").classList.remove("d-none");
            return;
        }

        removeLoadingOption();
        selectVisual.disabled = false;

        var initialOption = findFirstOption("signature") || findFirstOption("timestamp");
        if (initialOption != null) {
            initialOption.selected = true;
            displaySelectedRepresentation(initialOption);
        } else {
            representation.displayFirstSignatureOrTimestamp();
        }
    } catch (error) {
        console.error("Impossible d'initialiser la chronologie de validation", error);
        showSvgError();
    }
}

function initSelectOptions(ids, optgroupId, representationType, label) {
    var optgroup = document.getElementById(optgroupId);
    if (optgroup == null) {
        return;
    }

    if (ids == null || ids.length === 0) {
        optgroup.style.display = "none";
        return;
    }

    optgroup.style.display = "";
    for (var elementIdx = 0; elementIdx < ids.length; elementIdx++) {
        var id = String(ids[elementIdx]);
        var option = document.createElement("option");
        option.value = id;
        option.dataset.representationType = representationType;
        option.textContent = label + " " + (elementIdx + 1) + " — " + abbreviateIdentifier(id);
        option.title = id;
        optgroup.appendChild(option);
    }
}

function getSelectLabel(dataKey, fallback) {
    if (selectVisual == null || selectVisual.dataset[dataKey] == null) {
        return fallback;
    }
    return selectVisual.dataset[dataKey];
}

function abbreviateIdentifier(id) {
    if (id.length <= 48) {
        return id;
    }
    return id.substring(0, 28) + "…" + id.substring(id.length - 16);
}

function removeLoadingOption() {
    var loadingOption = selectVisual.querySelector("option[value='']");
    if (loadingOption != null) {
        loadingOption.remove();
    }
}

function findFirstOption(representationType) {
    return selectVisual.querySelector("option[data-representation-type='" + representationType + "']");
}

function displaySelectedRepresentation(option) {
    if (representation == null || option == null) {
        return;
    }

    var representationType = option.dataset.representationType;
    if (representationType === "signature") {
        representation.displaySignatureById(option.value);
    } else if (representationType === "evidence-record") {
        representation.displayEvidenceRecordById(option.value);
    } else if (representationType === "timestamp") {
        representation.displayTimestampById(option.value);
    } else if (representationType === "certificate-chain") {
        representation.displayCertificateChainById(option.value);
    }
}

function showSvgError() {
    var svgError = document.getElementById("es-id-svg-error");
    if (svgError != null) {
        svgError.classList.remove("d-none");
    }
    if (selectVisual != null) {
        selectVisual.disabled = true;
    }
}

if (selectVisual != null) {
    selectVisual.addEventListener("change", function() {
        if (representation == null || this.selectedIndex < 0) {
            return;
        }
        displaySelectedRepresentation(this.options[this.selectedIndex]);
    });
}
