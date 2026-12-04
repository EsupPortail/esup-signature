(() => {
    const documentsColumn = document.getElementById('es-id-documents-column');
    const favoritesColumn = document.getElementById('es-id-favorites-column');
    if (documentsColumn == null || favoritesColumn == null) {
        return;
    }
    try {
        const collapsed = localStorage.getItem('esup-favorites-sidebar-collapsed');
        const balanced = localStorage.getItem('esup-favorites-sidebar-balanced');
        let isCollapsed = favoritesColumn.dataset.hasFavorites !== 'true';
        if (collapsed != null) {
            isCollapsed = collapsed === 'true';
        }
        documentsColumn.classList.remove('col-lg-8', 'col-xl-9');
        favoritesColumn.classList.remove('col-lg-4', 'col-xl-3');
        favoritesColumn.classList.toggle('d-none', isCollapsed);
        if (!isCollapsed) {
            if (balanced === 'true') {
                documentsColumn.classList.add('col-lg-7');
                favoritesColumn.classList.add('col-lg-5');
            } else {
                documentsColumn.classList.add('col-lg-8', 'col-xl-9');
                favoritesColumn.classList.add('col-lg-4', 'col-xl-3');
            }
        }
    } catch (error) {
        console.debug('Unable to read home columns state', error);
    }
})();
