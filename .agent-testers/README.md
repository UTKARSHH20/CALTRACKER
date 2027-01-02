# Mobile agent testers, one manual run

`../.github/workflows/mobile-agent-testers.yml` runs
[mobile-agent-testers](https://github.com/pierridotite/mobile-agent-testers) (MIT) against this
app's Android build. It is a person pressing **Run workflow**, nothing else: no push, no pull
request, and it never gates a merge.

Three Android personas by default, from the harness's own `personas.json`:

| Persona | Phone | Why it is in the default three |
| --- | --- | --- |
| `anna` | Nexus 5, Android 11, text at 130% | the narrowest screen in the set, where fixed-width rows break |
| `malik` | Pixel 7, Android 14, dark theme | the ordinary path on a current phone, in dark |
| `grace` | Pixel 7, Android 14, text at 200%, high contrast | the layout at the largest text size |

## What it needs before the first run

The harness encrypts every screenshot and report on the runner, so only the holder of the private
key can read them. This repo is public, so the public half has to be ours, not the template's.

Already done:

- `.agent-testers/results_public.pem` is our key, committed. Its private half is in the Instinct
  vault under the entry **CALTRACKER agent-testers results key**. Save it to
  `~/.mobile-agent-testers/UTKARSHH20_CALTRACKER.pem` before you decrypt a run, which is the path
  `scripts/collect.sh` looks for. If the key is ever lost, replace the public key here with a new
  pair, and old runs stay unreadable.
- `ARTIFACT_PASSPHRASE` is set. It only carries the built APK between the two jobs.

One secret is left, in the repo's Settings > Secrets and variables > Actions > New repository
secret, under one of these exact names:

| Secret | What it is |
| --- | --- |
| `ANTHROPIC_API_KEY` | an Anthropic API key, paid per token |
| `CLAUDE_CODE_OAUTH_TOKEN` | a Claude subscription token instead, which spends plan usage rather than money |

The workflow reads either. Without one, every persona fails at the first model call.

Optional repository variables, from the harness's [docs/ci.md](https://github.com/pierridotite/mobile-agent-testers/blob/main/docs/ci.md):
`MAX_BUDGET_USD` (per agent, default 3), `LOOP_LIMIT` (default 12), `FAIL_ON` (leave empty: a run
warns, it never fails the build).

## Running it

```sh
gh workflow run mobile-agent-testers.yml
```

Or the whole thing in one line, with the personas spelled out:

```sh
gh workflow run mobile-agent-testers.yml -f personas=anna,malik,grace -f model=sonnet
```

Then collect the reports, which is where the findings are:

```sh
bash scripts/collect.sh <run id>   # in a copy of the harness repo
```

## What a run costs

Model usage per phone on Sonnet, measured across the harness's published runs: median $0.27,
90th percentile $0.48, highest $0.56. Three personas is therefore about $0.80 typical and under
$1.70 at the tail, with a hard stop of $3 per agent (`MAX_BUDGET_USD`), so the ceiling for a run is
$9. On a Claude subscription it counts against the plan instead of a bill. The runners are free for
a public repo. Time: about 15 to 25 minutes, build and emulator boots included.

## Removing it

Delete the workflow file, this folder, the two secrets, and the private key. Nothing else is left
behind: the harness adds nothing to the app and runs no server.
