import {test} from 'node:test';
import assert from 'node:assert/strict';
import {SignatureFlowController} from '../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js';

async function sign({isOtp = true, pending = 1, signAll = false, next = null} = {}) {
    globalThis.document = {
        location: {href: '/otp/signrequests/42'},
        querySelector: () => null,
        getElementById: () => ({style: {}, replaceChildren() {}})
    };
    globalThis.fetch = async () => ({ok: true, text: async () => ''});
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        state: {gotoNext: next},
        contextualSignAll: signAll,
        signUi: {
            signRequestId: 42, isOtp, nbPendingSignRequests: pending,
            nbSignRequests: pending, csrf: {parameterName: '_csrf', token: 'test'},
            getSelectedCertType: () => 'imageStamp'
        },
        reset() {},
        parseNexuSignRequestIds: () => null,
        setLaunchButtonsDisabled() {},
    });
    await flow.sendData({signAll});
    return document.location.href;
}

test('OTP signature redirects to confirmation after the last document', async () => {
    assert.equal(await sign(), '/otp-access/completed');
});

test('OTP signature keeps explicit navigation to the next document', async () => {
    assert.equal(await sign({pending: 2, next: '/otp/signrequests/43'}), '/otp/signrequests/43');
});

test('OTP signature keeps the workspace available when documents remain without automatic navigation', async () => {
    assert.equal(await sign({pending: 2}), '/otp/signrequests/42');
});

test('signing all OTP documents redirects to confirmation', async () => {
    assert.equal(await sign({pending: 2, signAll: true}), '/otp-access/completed');
});

test('internal signature retains its existing navigation', async () => {
    assert.equal(await sign({isOtp: false}), '/user/signrequests/42');
});
