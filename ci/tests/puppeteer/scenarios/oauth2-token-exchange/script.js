const assert = require("assert");
const cas = require("../../cas.js");

async function exchangeToken(token, fromType, toType, subjectExpiresIn) {
    const grantType = "urn:ietf:params:oauth:grant-type:token-exchange";
    let params = `grant_type=${encodeURIComponent(grantType)}&scope=${encodeURIComponent("read")}`;
    params += `&subject_token=${encodeURIComponent(token)}`;
    params += `&resource=${encodeURIComponent("https://localhost:9859/anything/backend")}`;
    const fromTokenType = encodeURIComponent(`urn:ietf:params:oauth:token-type:${fromType}`);
    const requestedTokenType = `urn:ietf:params:oauth:token-type:${toType}`;
    params += `&subject_token_type=${fromTokenType}`;
    params += `&requested_token_type=${encodeURIComponent(requestedTokenType)}`;

    const url = `https://localhost:8443/cas/oauth2.0/token?${params}`;
    await cas.log(`Exchanging token ${token}`);
    return cas.doPost(url, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, async (res) => {
        assert(res.data.access_token !== undefined);
        assert(res.data.token_type === "Bearer");
        assert(res.data.expires_in !== undefined);
        assert(res.data.issued_token_type === requestedTokenType);
        assert(res.data.scope === "read");
        assert(res.data.expires_in <= subjectExpiresIn);

        if (toType === "jwt") {
            const jwt = res.data.access_token;
            const decoded = await cas.decodeJwt(jwt);
            assert(decoded.sub === "client");
            assert(decoded.iss === "https://localhost:8443/cas");
            assert(decoded.aud === "https://localhost:9859/anything/backend");
            assert(decoded.iat !== undefined);
            assert(decoded.jti !== undefined);
            assert(decoded.grant_type === grantType);
            assert(decoded.client_id === "client");
        }
        return res.data;
    }, (error) => {
        throw `Operation failed: ${error}`;
    });
}

async function exchangeTokenForRefreshToken(token, subjectExpiresIn) {
    const grantType = "urn:ietf:params:oauth:grant-type:token-exchange";
    const refreshTokenType = "urn:ietf:params:oauth:token-type:refresh_token";
    let params = `grant_type=${encodeURIComponent(grantType)}&scope=${encodeURIComponent("read")}`;
    params += `&subject_token=${encodeURIComponent(token)}`;
    params += `&resource=${encodeURIComponent("https://localhost:9859/anything/backend")}`;
    params += `&subject_token_type=${encodeURIComponent("urn:ietf:params:oauth:token-type:access_token")}`;
    params += `&requested_token_type=${encodeURIComponent(refreshTokenType)}`;
    await cas.log(`Exchanging token ${token} for a refresh token`);
    return cas.doPost(`https://localhost:8443/cas/oauth2.0/token?${params}`, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, async (res) => {
        assert(res.data.access_token !== undefined);
        assert(res.data.refresh_token === undefined);
        assert(res.data.token_type === "N_A");
        assert(res.data.issued_token_type === refreshTokenType);
        assert(res.data.scope === "read");
        assert(res.data.expires_in <= subjectExpiresIn);
        return res.data;
    }, (error) => {
        throw `Operation failed: ${error}`;
    });
}

async function refreshAccessToken(refreshToken, refreshTokenExpiresIn) {
    const params = `grant_type=refresh_token&refresh_token=${encodeURIComponent(refreshToken)}`;
    await cas.log(`Refreshing with the exchanged refresh token ${refreshToken}`);
    await cas.doPost(`https://localhost:8443/cas/oauth2.0/token?${params}`, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, async (res) => {
        assert(res.data.access_token !== undefined);
        assert(res.data.token_type === "Bearer");
        assert(res.data.expires_in <= refreshTokenExpiresIn);
    }, (error) => {
        throw `Operation failed: ${error}`;
    });
}

async function verifyRefreshTokenSubjectIsRefused(refreshToken) {
    const grantType = encodeURIComponent("urn:ietf:params:oauth:grant-type:token-exchange");
    let params = `grant_type=${grantType}&subject_token=${encodeURIComponent(refreshToken)}`;
    params += `&subject_token_type=${encodeURIComponent("urn:ietf:params:oauth:token-type:refresh_token")}`;
    await cas.doPost(`https://localhost:8443/cas/oauth2.0/token?${params}`, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, (res) => {
        throw `Token exchange of a refresh token must be refused: ${res.data}`;
    }, (error) => {
        assert(error.response.status === 400);
        assert(error.response.data.error === "invalid_request");
    });
}

(async () => {
    const params = "grant_type=client_credentials&scope=read";
    const url = `https://localhost:8443/cas/oauth2.0/token?${params}`;
    await cas.log(`Calling ${url}`);

    await cas.doPost(url, "", {
        "Content-Type": "application/json",
        "Authorization": `Basic ${btoa("client:secret")}`
    }, async (res) => {
        await cas.log(res.data);
        assert(res.data.access_token !== undefined);
        assert(res.data.refresh_token !== undefined);

        await exchangeToken(res.data.access_token, "access_token", "access_token", res.data.expires_in);
        const exchanged = await exchangeToken(res.data.access_token, "access_token", "jwt", res.data.expires_in);

        await cas.log("Exchanging the JWT access token, as a JWT and as an access token");
        await exchangeToken(exchanged.access_token, "jwt", "access_token", exchanged.expires_in);
        await exchangeToken(exchanged.access_token, "access_token", "jwt", exchanged.expires_in);

        await cas.log("Exchanging the access token for a refresh token, and refreshing with it");
        const issuedRefreshToken = await exchangeTokenForRefreshToken(res.data.access_token, res.data.expires_in);
        await refreshAccessToken(issuedRefreshToken.access_token, issuedRefreshToken.expires_in);

        await cas.log("Refresh tokens are not subject tokens unless the token exchange policy allows them");
        await verifyRefreshTokenSubjectIsRefused(res.data.refresh_token);

    }, (error) => {
        throw `Operation failed: ${error}`;
    });

})();
