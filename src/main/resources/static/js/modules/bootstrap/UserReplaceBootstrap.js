export function initUserReplace() {
    const confirmTransferLink = document.getElementById('es-id-confirm-transfer');
    if (confirmTransferLink) {
        confirmTransferLink.addEventListener('click', event => {
            if (!window.confirm(confirmTransferLink.dataset.confirmMessage)) {
                event.preventDefault();
            }
        });
    }

}
