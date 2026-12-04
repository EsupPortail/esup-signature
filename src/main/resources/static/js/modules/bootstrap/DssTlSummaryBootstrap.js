document.querySelectorAll('tr > td > a > span').forEach(span => {
    span.addEventListener('click', event => {
        if (event.target.classList.contains('small_flag')) {
            event.stopPropagation();
        }
    });
});
