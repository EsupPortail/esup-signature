import test from 'node:test';
import assert from 'node:assert/strict';

import {buildLanguageUrl} from '../../main/resources/static/js/modules/i18n/LanguageSelector.js';

test('language selection preserves the current path, query parameters and anchor', () => {
    const targetUrl = buildLanguageUrl(
        'https://signature.example/user/signbooks?page=2&status=pending#request-42',
        'en'
    );

    assert.equal(targetUrl, '/user/signbooks?page=2&status=pending&lang=en#request-42');
});

test('language selection replaces an existing language and ignores unsupported locales', () => {
    assert.equal(
        buildLanguageUrl('https://signature.example/user?lang=en&page=3', 'fr'),
        '/user?lang=fr&page=3'
    );
    assert.equal(buildLanguageUrl('https://signature.example/user?page=3', 'de'), null);
});

test('Spanish selection preserves the current path, query parameters and anchor', () => {
    assert.equal(
        buildLanguageUrl('https://signature.example/user/signbooks?page=2&lang=fr#request-42', 'es'),
        '/user/signbooks?page=2&lang=es#request-42'
    );
});
