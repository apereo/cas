
const assert = require("assert");
const cas = require("../../cas.js");

/**
 * The error banner title and the cancel buttons of the dialogs on the token page come from the message bundle,
 * so they are translated rather than shown as hardcoded English text.
 */
async function verifyTranslatedLabels() {
    const browser = await cas.newBrowser(cas.browserOptions());
    const page = await cas.newPage(browser);
    await cas.gotoLoginWithAuthnMethod(page, undefined, "GoogleAuth", "es");
    await cas.loginWith(page);
    await cas.sleep(3000);
    await cas.submitForm(page, "#form-1");
    await cas.sleep(1000);
    const titles = await page.$$eval("#errorPanel h3", (elements) => elements.map((el) => el.textContent.trim()));
    await cas.log(`Error banner titles: ${titles}`);
    assert.deepStrictEqual(titles, ["Error"]);
    const cancelLabels = await page.$$eval(".button-cancel .mdc-button__label", (elements) => elements.map((el) => el.textContent.trim()));
    await cas.log(`Cancel button labels: ${cancelLabels}`);
    assert(cancelLabels.length > 0);
    assert(cancelLabels.every((label) => label === "Cancelar"));
    await cas.closeBrowser(browser);
}

(async () => {
    const browser = await cas.newBrowser(cas.browserOptions());
    const page = await cas.newPage(browser);
    await cas.gotoLoginWithAuthnMethod(page, undefined, "GoogleAuth");
    await cas.loginWith(page);
    await cas.sleep(3000);
    await cas.screenshot(page);
    await cas.assertVisibility(page, "#form-1");
    await cas.assertVisibility(page, "#name-RecordName");
    await cas.assertVisibility(page, "#id-1");
    await cas.assertVisibility(page, "#form-2");
    await cas.assertVisibility(page, "#name-RecordName2");
    await cas.assertVisibility(page, "#id-2");
    await cas.assertVisibility(page, "#register");
    await cas.submitForm(page, "#form-1");
    await cas.assertTextContentStartsWith(page, "#login p", "Your selected device for multifactor authentication is");
    await cas.assertVisibility(page, "#token");
    await cas.assertVisibility(page, "#login");
    await cas.assertVisibility(page, "#cancel");
    await cas.assertVisibility(page, "#registerButton");
    await cas.assertVisibility(page, "#selectDeviceButton");

    await cas.closeBrowser(browser);

    await verifyTranslatedLabels();
})();
