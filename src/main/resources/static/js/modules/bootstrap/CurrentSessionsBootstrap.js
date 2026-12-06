document.querySelectorAll('.js-confirm-submit').forEach(form => {
    form.addEventListener('submit', function(event) {
        if (!window.confirm(this.dataset.confirmMessage)) {
            event.preventDefault();
        }
    });
});
