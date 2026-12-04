document.getElementById('es-id-toggle-anonymous')?.addEventListener('click', function() {
    const showAnonymous = this.getAttribute('aria-pressed') !== 'true';
    document.querySelectorAll('#es-sessions-table-body .es-hidden-anonymous-session').forEach(session => {
        session.classList.toggle('d-none', !showAnonymous);
    });
    this.setAttribute('aria-pressed', String(showAnonymous));
    this.querySelectorAll('i').forEach(icon => {
        icon.classList.toggle('fi-rr-eye', showAnonymous);
        icon.classList.toggle('fi-rr-eye-crossed', !showAnonymous);
    });
});

document.querySelectorAll('.js-confirm-submit').forEach(form => {
    form.addEventListener('submit', function(event) {
        if (!window.confirm(this.dataset.confirmMessage)) {
            event.preventDefault();
        }
    });
});
