/*
 * Copyright (c) 2022, 2025, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * Licensed under the Universal Permissive License v 1.0 as shown at https://oss.oracle.com/licenses/upl/
 */

"use strict";
document.addEventListener('DOMContentLoaded', () => {
    const copy = document.getElementById('page-search-copy');
    const redirect = document.getElementById('search-redirect');
    const link = document.getElementById('page-search-link');
    function setTemplate() {
        link.textContent = location.href.split(/[#?]/)[0] + '?q=%s';
        if (redirect.checked) link.textContent += '&r=1';
        copy.onmouseenter?.();
    }
    copy.addEventListener('click', () => {
        copyToClipboard(link.textContent);
        switchCopyLabel(copy, copy.lastElementChild);
    });
    copy.onmouseenter = () => {};
    copy.disabled = false;
    redirect.disabled = false;
    redirect.addEventListener('change', setTemplate);
    setTemplate();
    const expand = document.getElementById('page-search-expand');
    expand.parentElement.addEventListener('toggle', () => {
        document.getElementById('es-doc-search-info').style.display = 'none';
        if (expand.parentElement.open) document.getElementById('es-doc-search-info').style.display = 'block';
    });
});
window.addEventListener('load', () => {
    const input = document.getElementById('page-search-input');
    const reset = document.getElementById('page-search-reset');
    const modules = document.getElementById('search-modules');
    const notify = document.getElementById('page-search-notify');
    const section = document.getElementById('result-section');
    const container = document.getElementById('result-container');
    const params = new URLSearchParams(location.search);
    let activeTab = params.get('c') || '';
    let fixedTab = Boolean(activeTab);
    let feelingLucky = Boolean(params.get('r'));
    let selectedLink = null;
    let visibleTabs = [];
    let timer;
    function moduleName() {
        if (modules) return modules.value;
        return '';
    }
    function setUrl() {
        const query = new URLSearchParams();
        if (input.value.trim()) {
            query.set('q', input.value.trim());
            if (activeTab && fixedTab) query.set('c', activeTab);
            if (moduleName()) query.set('m', moduleName());
        }
        let url = location.pathname;
        if (query.size) url += '?' + query;
        history.replaceState({query: input.value.trim()}, '', url);
    }
    function setSelected(link) {
        if (selectedLink === link) return;
        const previous = selectedLink;
        selectedLink = link;
        previous?.classList.remove('selected');
        previous?.blur();
        if (link) {
            link.classList.add('selected');
            link.focus({focusVisible: true});
        }
    }
    function table(category, items) {
        const element = document.createElement('div');
        element.id = 'es-doc-search-table-' + category;
        element.className = 'result-table';
        const header = document.createElement('div');
        header.id = 'es-doc-search-table-header-' + category;
        header.className = 'table-header';
        const descriptors = {modules: mdlDesc, packages: pkgDesc, types: clsDesc, members: mbrDesc, searchTags: tagDesc};
        for (const text of [descriptors[category], descDesc]) {
            const span = document.createElement('span');
            span.className = 'table-header';
            span.textContent = text;
            header.append(span);
        }
        element.append(header);
        for (const item of items) {
            const link = document.createElement('a');
            link.href = getURL(item.indexItem, category);
            link.className = 'search-result-link';
            const label = document.createElement('span');
            label.className = 'search-result-label';
            label.innerHTML = getResultLabel(item);
            const description = document.createElement('span');
            description.className = 'search-result-desc';
            description.textContent = getResultDescription(item);
            link.append(label, description);
            link.addEventListener('mousemove', () => {
                if (selectedLink !== link) setSelected(link);
            });
            link.addEventListener('focus', () => setSelected(link));
            link.addEventListener('mouseleave', () => {
                if (selectedLink === link) setSelected(null);
            });
            link.addEventListener('blur', () => {
                if (selectedLink === link) setSelected(null);
            });
            element.append(link);
        }
        return element;
    }
    function render(items) {
        const groups = {types: [], members: [], packages: [], modules: [], searchTags: []};
        // Index-loading notices are handled separately, never rendered as links.
        if (items.some(item => !item.indexItem)) {
            notify.textContent = messages.loading;
            return;
        }
        for (const item of items) groups[item.category].push(item);
        if (!activeTab || !groups[activeTab]?.length) activeTab = Object.keys(groups).find(key => groups[key].length) || '';
        if (feelingLucky && activeTab) {
            notify.textContent = messages.redirecting;
            location.href = getURL(groups[activeTab][0].indexItem, activeTab);
            return;
        }
        if (input.value.trim().endsWith('.') && items.length > 10) {
            if (activeTab === 'types' && groups.members.length > groups.types.length) activeTab = 'members';
            else if (activeTab === 'packages' && groups.types.length > groups.packages.length) activeTab = 'types';
        }
        notify.textContent = messages.noResult;
        if (items.length === 1) notify.textContent = messages.oneResult;
        else if (items.length > 1) notify.textContent = messages.manyResults.replace('{0}', items.length);
        container.replaceChildren();
        selectedLink = null;
        const populated = Object.keys(groups).filter(key => groups[key].length);
        const tabbed = items.length > 10 && populated.length > 1;
        visibleTabs = [];
        if (tabbed) visibleTabs = populated;
        const tabs = document.createElement('div');
        tabs.id = 'es-doc-search-tabs';
        tabs.className = 'table-tabs';
        if (tabbed) container.append(tabs);
        function select(category) {
            activeTab = category;
            setUrl();
            container.querySelectorAll('.result-table').forEach(element => element.remove());
            container.append(table(category, groups[category]));
            for (const button of tabs.children) {
                button.classList.toggle('active-table-tab', button.dataset.category === category);
                button.tabIndex = -1;
                if (button.dataset.category === category) button.tabIndex = 0;
            }
        }
        for (const category of populated) {
            let heading = document.createElement('span');
            let count = groups[category].length;
            if (count >= 1000) count = '999+';
            if (tabbed) {
                heading = document.createElement('button');
                heading.id = 'result-tab-' + category;
                heading.dataset.category = category;
                heading.addEventListener('click', () => { fixedTab = true; select(category); });
            }
            heading.className = 'page-search-header';
            heading.textContent = categories[category];
            const number = document.createElement('span');
            number.style.fontWeight = 'normal';
            number.textContent = ' (' + count + ')';
            heading.append(number);
            if (tabbed) tabs.append(heading);
            else {
                const groupHeader = document.createElement('div');
                groupHeader.id = 'es-doc-search-heading-' + category;
                groupHeader.className = 'table-tabs';
                groupHeader.append(heading);
                container.append(groupHeader, table(category, groups[category]));
            }
        }
        if (tabbed) select(activeTab);
        section.hidden = false;
        section.style.removeProperty('display');
    }
    function search() {
        setUrl();
        const term = input.value.trim();
        reset.style.visibility = 'hidden';
        if (term) reset.style.visibility = 'visible';
        if (!term) {
            notify.textContent = messages.enterTerm;
            activeTab = '';
            fixedTab = false;
            selectedLink = null;
            container.replaceChildren();
            section.hidden = true;
            return;
        }
        notify.textContent = messages.searching;
        doSearch({term, maxResults: 1200, module: moduleName()}, items => {
            if (input.value.trim() === term) render(items);
        });
    }
    input.addEventListener('input', () => {
        feelingLucky = false;
        clearTimeout(timer);
        timer = setTimeout(search, 100);
    });
    reset.addEventListener('click', () => { input.value = ''; search(); input.focus(); });
    modules?.addEventListener('change', () => {
        search();
        input.focus();
        try { localStorage.setItem('search-modules', modules.value); } catch (unsupported) {}
    });
    document.addEventListener('keydown', event => {
        if (event.ctrlKey || event.altKey || event.metaKey || event.target === modules) return;
        if (event.key === 'Escape' && input.value) {
            input.value = '';
            search();
            input.focus();
            event.preventDefault();
        } else if (['ArrowLeft', 'ArrowRight'].includes(event.key) && event.target !== input && visibleTabs.length > 1) {
            const index = visibleTabs.indexOf(activeTab);
            let next = Math.min(visibleTabs.length - 1, index + 1);
            if (event.key === 'ArrowLeft') next = Math.max(0, index - 1);
            const tab = document.getElementById('result-tab-' + visibleTabs[next]);
            if (tab) { tab.focus(); tab.click(); }
            event.preventDefault();
        } else if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
            const links = Array.from(container.querySelectorAll('.search-result-link'));
            const index = links.indexOf(selectedLink);
            const button = container.querySelector('.active-table-tab');
            if (event.key === 'ArrowDown') {
                if (document.activeElement === input && button) button.focus();
                else if (index < links.length - 1) setSelected(links[index + 1]);
            } else if (index > 0) setSelected(links[index - 1]);
            else { setSelected(null); (button || input).focus(); }
            event.preventDefault();
        } else if (event.key.length === 1 || event.key === 'Backspace') {
            setSelected(null);
            input.focus();
        }
    });
    input.disabled = false;
    input.setAttribute('autocapitalize', 'off');
    reset.disabled = false;
    if (modules) {
        try { modules.value = params.get('m') || localStorage.getItem('search-modules') || ''; } catch (unsupported) {}
    }
    input.value = params.get('q') || '';
    search();
    input.select();
    input.focus();
});
