try {
    window.sessionStorage.removeItem(`esup-signature.reports.unreadError.${document.body.dataset.esupUserId}`);
} catch { /* Storage is optional. */ }
