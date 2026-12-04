export function buildLanguageUrl(currentUrl, language) {
    if (language !== "fr" && language !== "en" && language !== "es") {
        return null;
    }

    const targetUrl = new URL(currentUrl);
    targetUrl.searchParams.set("lang", language);
    return targetUrl.pathname + targetUrl.search + targetUrl.hash;
}

function changeLanguage(event) {
    const languageLink = event.target.closest("[data-language]");
    if (languageLink == null) {
        return;
    }

    const targetUrl = buildLanguageUrl(window.location.href, languageLink.dataset.language);
    if (targetUrl == null) {
        return;
    }

    event.preventDefault();
    window.location.assign(targetUrl);
}

if (typeof document !== "undefined") {
    document.addEventListener("click", changeLanguage);
}
