# UniShop2 integration QA

This branch runs public CodeCart compatibility and OCMOD regression tests against the published 3.0.6.1 source at a fixed commit. The privately supplied theme archive is **not** contained in the repository or Actions artifacts. Its PHP, Twig, JS, packaging, theme settings and rendering tests run locally with the owner-supplied ZIP. Public CI results are not a claim that the private theme itself was built on GitHub.

Tests: native compatibility contracts, framework adapters, installable adapter, and actual OCMOD application loop synthetic regression. PHP 8.2–8.6 matrix. No deployment, publication or credentials.
