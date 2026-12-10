export function trackSectionNavigation(containerId, navigationId, sectionAttribute) {
    const container = document.getElementById(containerId);
    const navigation = document.getElementById(navigationId);
    if (!container || !navigation) {
        return;
    }

    const entries = Array.from(navigation.querySelectorAll(`[${sectionAttribute}]`))
        .map(button => ({button, section: document.getElementById(button.getAttribute(sectionAttribute))}))
        .filter(entry => entry.section);
    if (!entries.length) {
        return;
    }

    let clickedEntry = null;
    const update = () => {
        const top = container.getBoundingClientRect().top + container.clientTop;
        let active = entries[0];
        for (const entry of entries) {
            if (entry.section.getBoundingClientRect().top <= top + 1) {
                active = entry;
            }
        }
        if (container.scrollTop > 0 && container.scrollTop + container.clientHeight >= container.scrollHeight - 1) {
            active = entries[entries.length - 1];
        }
        if (clickedEntry) {
            active = clickedEntry;
        }
        for (const entry of entries) {
            const selected = entry === active;
            entry.button.classList.toggle('bg-secondary-subtle', selected);
            if (selected) {
                entry.button.setAttribute('aria-current', 'location');
            } else {
                entry.button.removeAttribute('aria-current');
            }
        }
    };

    navigation.addEventListener('click', event => {
        const button = event.target.closest(`[${sectionAttribute}]`);
        const entry = entries.find(candidate => candidate.button === button);
        if (entry) {
            clickedEntry = entry;
            update();
        }
    });
    const resumeScrollTracking = () => {
        clickedEntry = null;
        update();
    };
    container.addEventListener('wheel', resumeScrollTracking, {passive: true});
    container.addEventListener('touchstart', resumeScrollTracking, {passive: true});
    container.addEventListener('pointerdown', event => {
        if (!navigation.contains(event.target)) {
            resumeScrollTracking();
        }
    });
    container.addEventListener('keydown', event => {
        if (['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End', ' '].includes(event.key)) {
            resumeScrollTracking();
        }
    });
    container.addEventListener('scroll', update, {passive: true});
    window.addEventListener('resize', update);
    update();
}
