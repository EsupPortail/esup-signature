import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const templates = [
    'user/wizard/wiz-fast-sign.html',
    'user/wizard/wiz-new-step.html',
    'user/wizard/wiz-save-workflow.html',
    'user/wizard/wiz-workflow-sign.html',
    'user/wizard/includes/workflow-steps.html',
    'user/manage/list.html'
];

for (const template of templates) {
    test(`${template} reserves a skeleton for each user select before JavaScript loads`, () => {
        const source = readFileSync(new URL(`../../main/resources/templates/${template}`, import.meta.url), 'utf8');
        const selects = [...source.matchAll(/<select\b[^>]*class="select-users"[^>]*>/g)];
        const wrappers = [...source.matchAll(/<div[^>]*class="es-user-select-loading position-relative w-100"[^>]*>\s*<select\b[^>]*class="select-users"[^>]*>[\s\S]*?<\/select>\s*<div th:replace="~\{fragments\/widgets\/skeleton :: userSelect\([\s\S]*?\}\"><\/div>/g)];
        assert.ok(selects.length > 0);
        assert.equal(wrappers.length, selects.length);
        for (const wrapper of wrappers) {
            assert.match(wrapper[0], /aria-busy="true"/);
        }
        // External authentication options must stay in the select's parent.
        for (const match of source.matchAll(/<template[^>]*data-es-external-auth-template>/g)) {
            const preceding = source.slice(0, match.index).trimEnd();
            assert.ok(preceding.endsWith('-skeleton\')}\"></div>'));
        }
    });
}
