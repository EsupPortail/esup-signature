import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

test('navbar centers desktop actions and keeps the mobile language menu visible above the backdrop', () => {
    const resources = new URL('../../main/resources/', import.meta.url);
    const template = readFileSync(new URL('templates/fragments/layout/nav.html', resources), 'utf8');
    const dssClientStatus = template.match(/<li id="es-id-dss-client-status"[\s\S]*?<\/li>/)[0];
    assert.match(dssClientStatus, /class="px-2 py-2"/);
    assert.match(dssClientStatus, /<a id="es-id-link-dss-client-status" href="\/user\/users#appareils"\s+th:title="#\{dssClientSettings.title\}" th:aria-label="#\{dssClientSettings.title\}"\s+class="btn btn-sm btn-outline-secondary d-inline-flex align-items-center gap-1"/);
    assert.match(dssClientStatus, /id="es-id-navbar-dss-client-status" class="d-flex align-items-center gap-2 flex-wrap"/);
    assert.doesNotMatch(dssClientStatus, /stretched-link/);
    assert.match(dssClientStatus, /id="es-id-navbar-dss-client-status"/);
    const navLabels = [...template.matchAll(/<(?:span|b)([^>]*class="es-nav-item-label[^"]*"[^>]*)>/g)]
        .map(([, attributes]) => '<span' + attributes + '>A</span>').join('');
    assert.ok(template.includes('effectiveNavbarDark=${!isSwitchUser && ((navbarDark == true) != isUserOnSu)}'));
    assert.match(template, /id="es-id-navbar-delegation-badge" th:if="\$\{isUserOnSu && !isSwitchUser\}"/);
    for (const head of ['head.html', 'head-lite.html', 'head-full.html']) {
        const headTemplate = readFileSync(new URL('templates/fragments/layout/' + head, resources), 'utf8');
        assert.ok(headTemplate.includes("navigationTemplate == 'nav' && userEppn != null && authUserEppn != null && userEppn != authUserEppn && #authentication != null && #authentication.authenticated && #authentication.name != 'anonymousUser'"));
    }
    const delegationBadge = template.match(/<span id="es-id-navbar-delegation-badge"[^>]*><\/span>/)[0];
    const userToggle = template.match(/<button id="es-id-user-toggle"[\s\S]*?<\/button>/)[0];
    assert.ok(userToggle.indexOf('es-id-navbar-delegation-badge') < userToggle.indexOf('es-id-navbar-user-display-name'));
    assert.match(template, /th:if="\$\{effectiveNavbarDark\}" alt="Logo Esup-Signature" th:src="@\{\/images\/logo.svg\}"/);
    assert.match(template, /th:unless="\$\{effectiveNavbarDark\}" alt="Logo Esup-Signature" th:src="@\{\/images\/logo-alt.png\}"/);
    const delegation = template.match(/<div id="es-id-delegation-alert"[\s\S]*?<\/form>\s*<\/div>/)[0];
    assert.match(template, /th:classappend="\$\{ \{true: 'd-none'\}\[isUserOnSu\]\}"/);
    assert.match(template, /data-bs-toggle="collapse" data-bs-target="#es-id-user-infos"/);
    const badge = template.match(/<span id="es-id-navbar-badge-to-sign"(?:[^>"']|"[^"]*"|'[^']*')*>/)[0] + '79</span>';
    const circuit = template.match(/<button id="es-id-navbar-circuit-toggle"[\s\S]*?<\/button>/)[0];
    const menuToggle = template.match(/<button class="navbar-toggler"[\s\S]*?<\/button>/)[0];
    const signbooks = readFileSync(new URL('templates/user/signbooks/list.html', resources), 'utf8');
    const listToggle = signbooks.match(/<button id="es-id-signbooks-sidebar-toggle"[\s\S]*?<\/button>/)[0];
    const help = template.match(/<a id="link-help"[\s\S]*?<\/a>/)[0];
    const logout = template.match(/<form th:if="\$\{otpLogout[\s\S]*?<\/form>/)[0];
    const classes = id => template.match(new RegExp('id="' + id + '"[^>]*class="([^"]+)"'))[1];
    const css = [readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8'),
        ...['layout.css', 'style.css', 'overrides.css', 'medias.css', 'accessibility.css'].map(name => readFileSync(new URL('static/css/' + name, resources), 'utf8'))].join('\n');
    const language = readFileSync(new URL('templates/fragments/layout/language-selector.html', resources), 'utf8').split('<div id="es-id-display-controls"')[1].split('</html>')[0];
    const directory = mkdtempSync(join(tmpdir(), 'es-navbar-alignment-'));
    try {
        writeFileSync(join(directory, 'fixture.html'), `<!doctype html><style>${css}
* {transition: none !important;}</style>
            <header id="es-id-header" class="fixed-top"><nav id="es-id-navbar" class="${classes('es-id-navbar')}">
            ${circuit}<a class="navbar-brand d-flex ms-2 pe-2"><img id="logo" alt="" style="width:150px"></a>${menuToggle}
            <div id="es-id-navbar-toggle" class="${classes('es-id-navbar-toggle')}">
            <div id="es-id-navbar-offcanvas-header" class="offcanvas-header justify-content-end pb-0"><button class="btn-close"></button></div>
            <div id="es-id-navbar-offcanvas-body" class="${classes('es-id-navbar-offcanvas-body')}">
            <ul id="es-id-navbar-buttons" class="${classes('es-id-navbar-buttons')}">
            <li class="nav-item"><a class="btn">${navLabels}${badge}</a></li>
            <li class="nav-item"><a class="btn" style="height:32px">B</a></li></ul>
            <ul id="es-id-user-buttons" class="navbar-nav"><li class="nav-item d-flex align-items-center"><a id="es-id-user-toggle" class="btn">C${delegationBadge}</a>${logout}</li><li class="nav-item"><div id="es-id-display-controls"${language}</li><li class="nav-item d-flex align-items-center">${help}</li></ul>
            <div id="es-id-user-infos" class="${classes('es-id-user-infos')}"><div style="height:400px"></div></div>
            </div></div></nav></header>${listToggle}<main class="es-page-layout es-main-content" id="es-test-content"></main>`);
        writeFileSync(join(directory, 'test.html'), `<pre id="result"></pre><script>
            (async () => {
                const results = [];
                for (const [width, height] of [[320, 844], [390, 844], [575, 844], [576, 844], [767, 844], [768, 844], [991, 844], [992, 844], [1200, 844], [1600, 844], [992, 240], [1200, 240]]) {
                    const frame = document.createElement('iframe');
                    frame.style.height = height + 'px';
                    frame.style.width = width + 'px';
                    frame.src = 'fixture.html';
                    document.body.append(frame);
                    await new Promise(resolve => frame.onload = resolve);
                    const doc = frame.contentDocument;
                    doc.documentElement.classList.add('es-overlay-scrollbars');
                    const toggle = doc.getElementById('es-id-navbar-toggle');
                    if (width < 992) {
                        toggle.classList.add('show');
                        const backdrop = doc.createElement('div');
                        backdrop.className = 'offcanvas-backdrop show';
                        doc.body.append(backdrop);
                    }
                    const menu = doc.querySelector('.es-language-selector-menu');
                    if (width < 992) menu.querySelector('li').classList.add('d-none');
                    const before = toggle.getBoundingClientRect().height;
                    menu.classList.add('show');
                    const dropdownShift = Math.abs(before - toggle.getBoundingClientRect().height);
                    const center = element => {const rect = element.getBoundingClientRect(); return rect.y + rect.height / 2;};
                    const menuVisible = [...menu.querySelectorAll('a')].filter(link => link.getClientRects().length > 0).every(link => {
                        const rect = link.getBoundingClientRect();
                        return [rect.y + 1, rect.y + rect.height / 2, rect.bottom - 1].every(y =>
                            link.contains(doc.elementFromPoint(rect.x + rect.width / 2, y)));
                    });
                    let userPanel = null;
                    if (width >= 992) {
                        menu.classList.remove('show');
                        const panel = doc.getElementById('es-id-user-infos');
                        const navbarBefore = doc.getElementById('es-id-navbar-buttons').getBoundingClientRect().y;
                        panel.classList.add('show');
                        const rect = panel.getBoundingClientRect();
                        userPanel = {top: rect.top, bottom: rect.bottom, right: rect.right,
                            gap: rect.top - doc.getElementById('es-id-navbar').getBoundingClientRect().bottom,
                            shift: doc.getElementById('es-id-navbar-buttons').getBoundingClientRect().y - navbarBefore,
                            visible: panel.contains(doc.elementFromPoint(rect.x + rect.width / 2, rect.y + rect.height / 2))};
                    }
                    const help = doc.getElementById('link-help');
                    const helpRect = help.getBoundingClientRect();
                    const logoutRect = doc.getElementById('link-disconnect2').getBoundingClientRect();
                    const logo = doc.getElementById('logo').getBoundingClientRect();
                    const navbar = doc.getElementById('es-id-navbar').getBoundingClientRect();
                    results.push({width, height, userPanel, dropdownShift, menuVisible,
                        circuitVisible: doc.getElementById('es-id-navbar-circuit-toggle').getClientRects().length > 0,
                        listToggleVisible: doc.getElementById('es-id-signbooks-sidebar-toggle').getClientRects().length > 0,
                        logoCentered: Math.abs(logo.x + logo.width / 2 - navbar.x - navbar.width / 2) < 1,
                        helpVisible: helpRect.width > 0 && helpRect.height > 0,
                        helpGap: logoutRect.left - helpRect.right,
                        helpRowDifference: Math.abs(helpRect.y + helpRect.height / 2 - logoutRect.y - logoutRect.height / 2),
                        labelsVisible: [...doc.querySelectorAll('.es-nav-item-label')].every(label => label.getClientRects().length > 0),
                        badgeVisible: doc.getElementById('es-id-navbar-badge-to-sign').getClientRects().length > 0,
                        menuPosition: frame.contentWindow.getComputedStyle(menu).position,
                        headerRight: doc.getElementById('es-id-header').getBoundingClientRect().right,
                        viewportRight: doc.documentElement.getBoundingClientRect().right,
                        contentTop: frame.contentWindow.getComputedStyle(doc.getElementById('es-test-content')).paddingTop,
                        navbarHeight: doc.getElementById('es-id-navbar').getBoundingClientRect().height,
                        navbar: Math.abs(center(doc.getElementById('es-id-navbar')) - center(doc.getElementById('es-id-navbar-buttons'))),
                        groups: Math.abs(center(doc.getElementById('es-id-navbar-buttons')) - center(doc.getElementById('es-id-user-buttons'))),
                        buttons: Math.abs(center(doc.querySelector('#es-id-navbar-buttons a')) - center(doc.querySelectorAll('#es-id-navbar-buttons a')[1])),
                        mobileAlignment: frame.contentWindow.getComputedStyle(doc.getElementById('es-id-navbar-buttons')).alignItems});
                    const contrastColors = [];
                    for (const theme of ['light', 'dark']) {
                        doc.getElementById('es-id-navbar').setAttribute('data-bs-theme', theme);
                        const themeStyle = doc.createElement('style');
                        themeStyle.textContent = ${JSON.stringify(Object.fromEntries(['light', 'dark'].map(theme => [theme, readFileSync(new URL('static/css/navbar-' + theme + '.css', resources), 'utf8')])))}[theme];
                        doc.head.append(themeStyle);
                        const expected = frame.contentWindow.getComputedStyle(doc.getElementById('es-id-language-selector-button')).color;
                        contrastColors.push({theme, expected,
                            icon: frame.contentWindow.getComputedStyle(doc.getElementById('es-id-accessibility-contrast-icon')).color});
                    }
                    results[results.length - 1].contrastColors = contrastColors;
                    doc.getElementById('es-id-user-infos').classList.add('d-none');
                    const actions = doc.getElementById('es-id-navbar-buttons');
                    actions.innerHTML = '<li class="nav-item"><a class="btn">Accueil</a></li><li class="nav-item">' + ${JSON.stringify(delegation)} + '</li>';
                    doc.getElementById('es-id-delegation-identity').querySelector('strong').textContent = 'Mode délégation actif';
                    doc.getElementById('es-id-delegation-actors').textContent = 'David Lemaignent agit pour Démo Esup';
                    doc.getElementById('es-id-navbar-delegation-badge').textContent = 'Délégué';
                    const delegationBadgeRect = doc.getElementById('es-id-navbar-delegation-badge').getBoundingClientRect();
                    const alert = doc.getElementById('es-id-delegation-alert').getBoundingClientRect();
                    const exit = doc.getElementById('es-id-link-undelegate').getBoundingClientRect();
                    results[results.length - 1].delegation = {
                        dirtyIndicator: frame.contentWindow.getComputedStyle(doc.getElementById('es-id-delegation-alert'), '::after').content,
                        badgeVisible: delegationBadgeRect.width > 0 && delegationBadgeRect.height > 0,
                        height: doc.getElementById('es-id-navbar').getBoundingClientRect().height,
                        right: alert.right, viewport: width, alertHeight: alert.height,
                        exitInside: exit.left >= alert.left && exit.right <= alert.right && exit.top >= alert.top && exit.bottom <= alert.bottom,
                        panelHidden: doc.getElementById('es-id-user-infos').getClientRects().length === 0
                    };
                }
                document.getElementById('result').textContent = JSON.stringify(results);
            })();</script>`);
        const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', ['--headless', '--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--virtual-time-budget=3000', '--dump-dom', 'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        const results = JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]);
        assert.equal(results.length, 12);
        for (const result of results) {
            assert.equal(result.circuitVisible, result.width < 576, JSON.stringify(result));
            assert.equal(result.listToggleVisible, result.width >= 576 && result.width < 1200, JSON.stringify(result));
            if (result.width < 576) assert.equal(result.logoCentered, true, JSON.stringify(result));
            assert.equal(result.badgeVisible, true, JSON.stringify(result));
            assert.equal(result.helpVisible, true, JSON.stringify(result));
            if (result.width < 992) {
                assert.ok(result.helpGap >= 0 && result.helpGap <= 9, JSON.stringify(result));
                assert.ok(result.helpRowDifference < 1, JSON.stringify(result));
            }
            if (result.width < 992) assert.equal(result.labelsVisible, true, JSON.stringify(result));
            assert.equal(result.navbarHeight, 51);
            assert.equal(result.delegation.height, 51);
            for (const colors of result.contrastColors) {
                assert.equal(colors.icon, colors.expected, JSON.stringify(colors));
            }
            assert.notEqual(result.contrastColors[0].icon, result.contrastColors[1].icon);
            assert.equal(result.delegation.dirtyIndicator, '""');
            assert.equal(result.delegation.badgeVisible, true);
            assert.equal(result.delegation.alertHeight, 44);
            assert.ok(result.delegation.right <= result.delegation.viewport, JSON.stringify(result));
            assert.equal(result.delegation.exitInside, true, JSON.stringify(result));
            assert.equal(result.delegation.panelHidden, true);
            assert.equal(result.headerRight, result.viewportRight, JSON.stringify(result));
            assert.equal(result.menuPosition, 'absolute');
            assert.equal(result.menuVisible, true, JSON.stringify(result));
            assert.equal(result.dropdownShift, 0, JSON.stringify(result));
            if (result.width >= 1200) assert.equal(result.contentTop, '99px');
            else assert.equal(result.contentTop, '51px');
            if (result.width >= 992) {
                assert.ok(result.userPanel.gap >= 0 && result.userPanel.gap <= 4, JSON.stringify(result));
                assert.ok(result.userPanel.bottom <= result.height, JSON.stringify(result));
                assert.ok(result.userPanel.right <= result.viewportRight, JSON.stringify(result));
                assert.equal(result.userPanel.shift, 0);
                assert.equal(result.userPanel.visible, true);
                assert.ok(result.navbar < 1, JSON.stringify(result));
                assert.ok(result.groups < 1, JSON.stringify(result));
                assert.ok(result.buttons < 1, JSON.stringify(result));
            } else {
                assert.notEqual(result.mobileAlignment, 'center');
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});

test('desktop user name opens and closes its panel without navigation and is disabled during delegation', () => {
    const template = readFileSync('src/main/resources/templates/fragments/layout/nav.html', 'utf8');
    const toggle = template.match(/<button id="es-id-user-toggle"[\s\S]*?<\/button>/)[0]
        .replace(/\s+th:[\w-]+="[^"]*"/g, '');
    assert.match(toggle, /type="button"/);
    assert.match(toggle, /data-bs-target="#es-id-user-infos"/);
    const bootstrap = readFileSync('node_modules/bootstrap/dist/js/bootstrap.bundle.min.js', 'utf8');
    const directory = mkdtempSync(join(tmpdir(), 'es-user-toggle-'));
    try {
        writeFileSync(join(directory, 'test.html'), `<!doctype html>
            <form id="es-test-form">${toggle}</form>
            <div id="es-id-user-infos" class="collapse"></div>
            <pre id="result"></pre><script>${bootstrap}</script><script>
            (async () => {
                let submitted = false;
                document.getElementById('es-test-form').addEventListener('submit', event => {submitted = true; event.preventDefault();});
                const toggle = document.getElementById('es-id-user-toggle');
                toggle.addEventListener('click', event => event.stopPropagation());
                const label = document.getElementById('es-id-navbar-user-display-name');
                const panel = document.getElementById('es-id-user-infos');
                const locationBefore = location.href;
                label.click();
                await new Promise(resolve => setTimeout(resolve, 50));
                const opened = panel.classList.contains('show');
                label.click();
                await new Promise(resolve => setTimeout(resolve, 50));
                const closed = !panel.classList.contains('show');
                toggle.disabled = true;
                toggle.click();
                await new Promise(resolve => setTimeout(resolve, 50));
                document.getElementById('result').textContent = JSON.stringify({opened, closed, submitted,
                    navigated: location.href !== locationBefore, disabledClosed: !panel.classList.contains('show')});
            })();</script>`);
        const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', ['--headless', '--no-sandbox', '--disable-gpu', '--virtual-time-budget=2000', '--dump-dom', 'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        assert.deepEqual(JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]),
            {opened: true, closed: true, submitted: false, navigated: false, disabledClosed: true});
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});

test('switch user keeps Bootstrap danger colors and an explicit exit in both configured themes', () => {
    const resources = new URL('../../main/resources/', import.meta.url);
    const template = readFileSync(new URL('templates/fragments/layout/nav.html', resources), 'utf8');
    const alert = template.match(/<div id="es-id-switch-user-alert"[\s\S]*?<\/form>\s*<\/div>/)[0]
        .replace(/\s+th:[\w-]+="[^"]*"/g, '')
        .replace(/(<strong[^>]*>)(<\/strong>)/, '$1Mode switch user actif$2')
        .replace(/(<span id="es-id-switch-user-actors"[^>]*>)(<\/span>)/, '$1administrator agit pour Démo Esup$2')
        .replace('<span></span>', '<span>Revenir à mon compte</span>');
    const bootstrap = readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8');
    const layout = readFileSync(new URL('static/css/layout.css', resources), 'utf8');
    const directory = mkdtempSync(join(tmpdir(), 'es-switch-user-'));
    try {
        for (const theme of ['light', 'dark']) {
            const themeCss = readFileSync(new URL('static/css/navbar-' + theme + '.css', resources), 'utf8');
            writeFileSync(join(directory, 'test.html'), `<!doctype html><style>${bootstrap}\n${layout}\n${themeCss}</style>
                <nav id="es-id-navbar" data-bs-theme="light" data-es-switch-user="true" class="bg-danger-subtle text-danger-emphasis border-danger d-flex flex-column flex-lg-row align-items-stretch align-items-lg-center">
                    ${alert}<button id="es-test-link" class="btn es-btn-transparent">Accueil</button>
                </nav><pre id="result"></pre><script>
                const navbar = getComputedStyle(document.getElementById('es-id-navbar'));
                const link = getComputedStyle(document.getElementById('es-test-link'));
                const exit = document.getElementById('es-id-link-su');
                document.getElementById('result').textContent = JSON.stringify({
                    background: navbar.backgroundColor, color: link.color, exit: exit.textContent.trim(),
                    visible: exit.getBoundingClientRect().width > 100,
                    overflow: document.documentElement.scrollWidth > innerWidth
                });</script>`);
            for (const width of [390, 1200]) {
                const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', [
                    '--headless', '--no-sandbox', '--disable-gpu', '--window-size=' + width + ',800',
                    '--dump-dom', 'file://' + join(directory, 'test.html')
                ], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
                const result = JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]);
                assert.deepEqual(result, {background: 'rgb(248, 215, 218)', color: 'rgb(88, 21, 28)',
                    exit: 'Revenir à mon compte', visible: true, overflow: false}, theme + ' at ' + width);
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});
