(() => {
    const navigateWithFilters = (updates) => {
        const currentUrl = new URL(window.location.href);
        const targetUrl = new URL(window.location.href);

        Object.entries(updates).forEach(([key, value]) => {
            if (Array.isArray(value)) {
                if (value.length > 0) {
                    targetUrl.searchParams.set(key, value.join(','));
                } else {
                    targetUrl.searchParams.delete(key);
                }
                return;
            }

            if (value == null || value === '') {
                targetUrl.searchParams.delete(key);
            } else {
                targetUrl.searchParams.set(key, value);
            }
        });

        if (targetUrl.pathname === currentUrl.pathname && targetUrl.search === currentUrl.search) {
            return;
        }

        window.location.assign(targetUrl.pathname + targetUrl.search + targetUrl.hash);
    };

    const showFiltersWhenReady = () => {
        document.querySelectorAll('.es-admin-list-loading').forEach(content => {
            const selects = content.querySelectorAll('.admin-list-filters select.es-slim-select-simple, .admin-list-filters select.es-slim-select-tags');
            let attempts = 0;
            const reveal = () => {
                const ready = Array.from(selects).every(select => select.nextElementSibling?.classList.contains('ss-main'));
                if (ready || attempts >= 60) {
                    content.querySelectorAll('.admin-list-filters-loading').forEach(filters => {
                        filters.classList.remove('admin-list-filters-loading');
                    });
                    content.classList.remove('es-admin-list-loading');
                    content.setAttribute('aria-busy', 'false');
                    return;
                }
                attempts++;
                requestAnimationFrame(reveal);
            };
            reveal();
        });
    };

    const normalize = value => value.trim().toLocaleLowerCase();

    document.querySelectorAll('.js-admin-list-filter').forEach(select => {
        select.addEventListener('change', function () {
            const filterName = this.dataset.filterName;
            if (!filterName) {
                return;
            }

            if (this.multiple) {
                navigateWithFilters({[filterName]: Array.from(this.selectedOptions).map(option => option.value)});
                return;
            }

            navigateWithFilters({[filterName]: this.value});
        });
    });

    document.querySelectorAll('.js-search-name').forEach(input => {
        const table = document.getElementById(input.dataset.tableId);
        const columnIndex = Number(input.dataset.colIndex);
        if (!table || Number.isNaN(columnIndex)) {
            return;
        }

        input.addEventListener('input', () => {
            const search = normalize(input.value);
            table.querySelectorAll('tbody tr').forEach(row => {
                const cell = row.cells[columnIndex];
                row.classList.toggle('d-none', search !== '' && !normalize(cell?.textContent || '').includes(search));
            });
        });
    });

    const collator = new Intl.Collator(document.documentElement.lang || 'fr', {numeric: true, sensitivity: 'base'});
    const sortValue = cell => {
        if (!cell) {
            return '';
        }
        if (cell.dataset.sortValue !== undefined) {
            return cell.dataset.sortValue;
        }
        const input = cell.querySelector('input');
        if (input) {
            return input.value;
        }
        return cell.textContent.trim();
    };

    document.querySelectorAll('.js-sort-column').forEach(button => {
        const table = document.getElementById(button.dataset.tableId);
        const columnIndex = Number(button.dataset.colIndex);
        if (!table || !table.tBodies.length || Number.isNaN(columnIndex)) {
            return;
        }

        button.addEventListener('click', () => {
            const tbody = table.tBodies[0];
            let direction = 1;
            let sortDirection = 'asc';
            let ariaSort = 'ascending';
            let iconClass = 'fi fi-rr-sort-amount-down';
            if (button.dataset.direction === 'asc') {
                direction = -1;
                sortDirection = 'desc';
                ariaSort = 'descending';
                iconClass = 'fi fi-rr-sort-amount-up';
            }
            table.querySelectorAll('.js-sort-column').forEach(other => {
                delete other.dataset.direction;
                other.closest('th').setAttribute('aria-sort', 'none');
                other.querySelector('i').className = 'fi fi-rr-sort-alt';
            });
            button.dataset.direction = sortDirection;
            button.closest('th').setAttribute('aria-sort', ariaSort);
            button.querySelector('i').className = iconClass;

            Array.from(tbody.rows)
                .sort((a, b) => direction * collator.compare(sortValue(a.cells[columnIndex]), sortValue(b.cells[columnIndex])))
                .forEach(row => tbody.appendChild(row));
        });
        if (button.dataset.defaultSort === 'asc') {
            button.click();
        }
    });

    document.querySelectorAll('.js-stop-propagation').forEach(element => {
        element.addEventListener('click', event => event.stopPropagation());
    });

    showFiltersWhenReady();
})();
