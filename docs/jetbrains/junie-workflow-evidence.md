# Shotcall: Junie tournament workflow evidence

The [workflow story](../../AI_SHOWCASE.md) separates the JetBrains IntelliJ IDEA
review work, Junie's feature contribution, and independent follow-up verification.
This note is an evidence index, not a transcript. It includes no private prompts,
session metadata, accounts, or credentials.

## Revisions and recorded builds

| Stage | Public source | Observed archive SHA-256 |
| --- | --- | --- |
| Booth baseline before Junie | [`0db12cb`](https://github.com/merridian-forge/shotcall/commit/0db12cb51e0cd372fec864ba521dea8d29a2396d) | `0d593a475c070c1733f842622f95dffc5b941b2eaeaaf548face3dd135294452` |
| Junie tournament review imported into Git | [`e1bff9b`](https://github.com/merridian-forge/shotcall/commit/e1bff9b5cb1fac9d9952b539f9fdfebe06d1655a) | `4dd5aeadcd076900e3510f6348a4f081fa1c1f2a489ce67f2b7a911193b5db2c` |
| Independent hardening of save recovery | [`732f224`](https://github.com/merridian-forge/shotcall/commit/732f2249aecfc52a9cab2e98ec10d98915237788) | `3d3d76ea722e9d45488081b1ecb4c75b87446e9faa26ed57d7204e1501a86139` |

These hashes refer to the archives used in historical testing. They are not
promises that a fresh ZIP will have the same timestamp metadata or byte hash.
The source links show the actual code changes. The copied Junie review is
an import of the implementation, not evidence that Junie authored the entire
application or executed the later tests.

## Recorded reproduction

The [sanitized browser output](junie-score-replay.txt) was captured by replaying
the three exact archived builds listed above. In this focused five-attempt repeat,
a fresh observer had both scores **0/5** times on the legacy build, **5/5** on the
Junie review, and **5/5** after hardening. The two injected recovery failures
reproduced on the Junie review and passed after the independent fix. These are
scripted browser observations, not a population-wide failure rate, human test, or
measurement of how quickly Junie authored the implementation.

## How to reproduce

Use an isolated checkout at each commit and build its production distribution
with JDK 21:

```sh
./gradlew jsBrowserDistribution
```

With Python Playwright and local Chromium available, run the
[reproduction script](verify-junie-score.py) from a current checkout. Point it to
the historical checkout's build output, not the public endpoint:

```sh
python3 docs/jetbrains/verify-junie-score.py \
  /path/to/old-checkout/build/dist/js/productionExecutable \
  --stage baseline --attempts 5 --chrome /usr/bin/google-chrome
```

Use `--stage junie` for `e1bff9b` and `--stage hardened` for `732f224`; use the
same command shape with a separately built production directory or a retained
trusted ZIP of that stage. Every run opens a disposable browser profile,
restricts page traffic to its local loopback origin, and signs synthetic tags.
It uses one actual scenario choice, then advances the browser clock to finish
the run. It is not a real-time throughput test. Its failure cases interrupt only
the pending-record delete or the durable score write on an individual test page.

The baseline race is intermittent. If a repeat does not lose a score, the script
reports that sample as inconclusive rather than calling it proof of no defect.
The published [20-turn booth report](../booth-endurance.md) is a different,
normal-speed qualification on a later release.
