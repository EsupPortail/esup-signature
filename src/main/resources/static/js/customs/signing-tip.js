(() => {
    const signingTip = document.getElementById('es-id-signing-tip-pdf');
    if (signingTip) {
        let hiddenOnDesktop = false;
        try {
            hiddenOnDesktop = window.localStorage.getItem(`esup-signature.panel.hidden.${document.body.dataset.esupUserId}`) === 'true';
        } catch {
            // The panel remains open by default when preferences are unavailable.
        }
        if (window.matchMedia('(min-width: 1400px)').matches && !hiddenOnDesktop) {
            signingTip.textContent = signingTip.dataset.panelTip;
        } else {
            signingTip.textContent = signingTip.dataset.fullwidthTip;
        }
    }
})();
