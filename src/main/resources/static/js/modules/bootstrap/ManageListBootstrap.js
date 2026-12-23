(() => {
    const table = document.getElementById('es-manage-table');
    if (!table) {
        return;
    }
    const type = document.getElementById('es-manage-type-filter');
    const name = document.getElementById('es-manage-name-filter');
    const tags = document.getElementById('es-manage-tags-filter');
    const normalize = value => value.trim().toLocaleLowerCase();
    const filter = () => {
        const selectedTagIds = Array.from(tags.selectedOptions, option => option.value);
        Array.from(table.tBodies[0].rows).forEach(row => {
            let matchesType = true;
            if (type.value === 'form') {
                matchesType = row.dataset.form === 'true';
            } else if (type.value === 'workflow') {
                matchesType = row.dataset.form === 'false';
            }
            row.classList.toggle('d-none', !(matchesType
                && normalize(row.cells[1].textContent).includes(normalize(name.value))
                && selectedTagIds.every(id => Array.from(row.cells[2].querySelectorAll('[data-tag-id]'))
                    .some(tag => tag.dataset.tagId === id))));
        });
    };
    type.addEventListener('change', filter);
    name.addEventListener('input', filter);
    tags.addEventListener('change', filter);
})();
