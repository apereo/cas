const assert = require("assert");
const cas = require("../../cas.js");

async function exchangeForJwt(subjectToken, subjectTokenType, actorToken) {
    let params = `grant_type=${encodeURIComponent("urn:ietf:params:oauth:grant-type:token-exchange")}`;
    params += `&scope=${encodeURIComponent("openid")}`;
    params += `&subject_token=${encodeURIComponent(subjectToken)}`;
    params += `&subject_token_type=${encodeURIComponent(`urn:ietf:params:oauth:token-type:${subjectTokenType}`)}`;
    params += `&requested_token_type=${encodeURIComponent("urn:ietf:params:oauth:token-type:jwt")}`;
    params += `&actor_token=${encodeURIComponent(actorToken)}`;
    params += `&actor_token_type=${encodeURIComponent("urn:ietf:params:oauth:token-type:access_token")}`;
    await cas.log(`Exchanging ${subjectTokenType} subject token for a JWT, with an actor`);
    return cas.doPost(`https://localhost:8443/cas/oidc/token?${params}`, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, async (res) => {
        assert(res.data.access_token !== undefined);
        assert(res.data.issued_token_type === "urn:ietf:params:oauth:token-type:jwt");
        return res.data.access_token;
    }, (error) => {
        throw `Operation failed: ${error}`;
    });
}

(async () => {
    const url = "https://localhost:8443/cas/oidc/token?grant_type=client_credentials&scope=openid";
    await cas.log(`Obtaining an access token from ${url}`);
    const accessToken = await cas.doPost(url, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, (res) => res.data.access_token, (error) => {
        throw `Operation failed: ${error}`;
    });

    await cas.log("A delegated token issued by a stateless ticket registry keeps its actor");
    const delegated = await exchangeForJwt(accessToken, "access_token", accessToken);
    const decoded = await cas.decodeJwt(delegated);
    assert(decoded.sub === "client");
    assert(decoded.act.sub === "client");
    assert(decoded.act.act === undefined);

    await cas.log("Exchanging the delegated token again nests its actor under the new one");
    const redelegated = await exchangeForJwt(delegated, "jwt", accessToken);
    const redecoded = await cas.decodeJwt(redelegated);
    assert(redecoded.sub === "client");
    assert(redecoded.act.sub === "client");
    assert(redecoded.act.act.sub === "client");
})();
