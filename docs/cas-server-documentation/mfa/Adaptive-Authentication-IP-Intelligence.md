---
layout: default
title: CAS - Adaptive Authentication - IP Intelligence
category: Multifactor Authentication
---

{% include variables.html %}

# Adaptive Authentication - IP Intelligence

CAS provides you with the capability to examine the client IP address and decide whether access should be granted. This may be useful
to detect bot, proxy or VPN traffic and protect your deployment from fraud, automated attacks, crawlers, etc.

The result of the IP address examination may either ban and request the request, allow it to go through, or present a score 
to indicate the probability of an IP address that may be questionable. If the result is ranked score, it will be compared against
the configured risk threshold to determine whether the request may proceed.

Banned IP address can either be defined as patterns in the CAS settings, or they may be examined using the listed strategies below.
 
{% tabs ipintelops %}

{% tab ipintelops REST %}

The client IP address is submitted to a REST endpoint as the
header `clientIpAddress` under a `GET` request. The expected result status codes are the following:

| Code         | Description                                                                                     |
|--------------|-------------------------------------------------------------------------------------------------|
| `401`, `403` | IP address is banned and the request will be rejected.                                          |
| `200`, `202` | IP address is allowed and the request may proceed.                                              |
| All Others   | Response body is expected to contain a score between `1` and `0`, (`1=Banned` and `0=Allowed`). |

{% include_cached casproperties.html properties="cas.authn.adaptive.ip-intel.rest" %}

{% endtab %}

{% tab ipintelops <i class="fa fa-file-code px-1"></i>Groovy %}

To prepare CAS to support and integrate with Apache Groovy, please [review this guide](../integration/Apache-Groovy-Scripting.html).

The client IP address may be examined using a Groovy script whose outline should match the following:

```groovy
import org.apereo.cas.authentication.principal.*
import org.apereo.cas.authentication.*
import org.apereo.cas.util.*
import org.apereo.cas.authentication.adaptive.intel.*

def run(Object[] args) {
    def (requestContext,clientIpAddress,logger) = args
    
    logger.info("Client ip address provided is ${clientIpAddress}")
    
    if (ipAddressIsRejected())
        return IPAddressIntelligenceResponse.banned()
    
    return IPAddressIntelligenceResponse.allowed()
}
```

{% include_cached casproperties.html properties="cas.authn.adaptive.ip-intel.groovy" %}

To prepare CAS to support and integrate with Apache Groovy, please [review this guide](../integration/Apache-Groovy-Scripting.html).

{% endtab %}

{% tab ipintelops BlackDot %}

Please [see this link](https://getipintel.net/) for more info. A valid subscription is required for large query counts.

<div class="alert alert-warning">:warning: <strong>Usage Warning!</strong><p>This is a free service, 
primarily useful for development, testing and demos. Production deployments 
of this service require a subscription that can handle the expected query count and load.</p></div>

Note that a valid email that is checked frequently must be used in the contact
field or else the service might be disabled without notice. Furthermore, **DO NOT** exceed more
than 500 queries per day & 15 queries per minute. See [FAQ](https://getipintel.net/#FAQ) for further information.

{% include_cached casproperties.html properties="cas.authn.adaptive.ip-intel.black-dot" %}

{% endtab %}

{% tab ipintelops VPNDetection %}

The client IP address is looked up with [VPNDetection](https://vpndetection.io/). Set `api-key` to your account's API key: 
a free key answers the VPN flag on its quota, and an answer without the VPN flag bans the address. 
VPN and Tor exit IP addresses are banned. Relays such as iCloud Private Relay are allowed unless configured otherwise, 
since regular users of a browser or device often connect through one. See the service's [terms](https://vpndetection.io/terms) 
and [privacy policy](https://vpndetection.io/privacy) for how lookups are handled.

{% include_cached casproperties.html properties="cas.authn.adaptive.ip-intel.vpn-detection" %}

{% endtab %}

{% endtabs %}
