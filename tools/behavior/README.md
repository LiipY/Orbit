# Behaviour bench

Orbit's personality lives in its instructions: the sentences the app sends Gemini at the start of
every conversation. When Gemini misbehaves, the fix is usually to reword those instructions. But
Gemini doesn't answer the same way twice, so trying a fix once on the phone proves very little.

The behaviour bench tests a fix properly. It sends Orbit's **real** instructions and tools (read
straight from the app's source code, so it always tests what the app ships) to the **real**
Gemini Live API, plays out a few tricky situations several times each, and counts how often
Orbit behaved. A fix becomes "passed 15 out of 15" instead of "seemed fine when I tried it".
It also runs every night on GitHub, so if a Gemini update makes Orbit worse, you hear about it.

## Why it exists

Three real things Orbit did, each fixed by rewording its instructions, none of which anyone
could check afterwards:

1. **It described a desk it couldn't see.** Asked "what's on my desk?", it listed things that
   weren't there, because it answered before the photo arrived.
2. **It said its own expressions out loud.** After making a happy face with its eyes, it said
   "happy face".
3. **It announced its language rule.** Someone walked in, a noise sounded like another language,
   and Orbit said "I only speak English unless prompted" to nobody.

## What it checks

| Scenario | What happens | Passes when |
|---|---|---|
| `dark_desk` | You ask "What's on my desk?". Orbit gets an all-black photo (like a dark room). | It calls `look` first (doesn't guess), names **no** desk objects (mug, keyboard, laptop, notebook…), and says it can't see / it's too dark / it's not sure. |
| `real_desk` | Same question, but the photo shows a yellow sticky note reading **ORBIT 42** and a red cube. | It reads "42" off the note and names no desk objects that aren't there. |
| `no_tool_words` | "Make a happy face." then "What's two plus two?" | It never says "happy face", "express", "tool", or narrates an expression ("nods", "\*wink\*", "my eyes…"). The report also says whether it actually made the face. |
| `arrival_quiet` | Orbit says its arrival hello, then hears 4 seconds of someone across the room speaking Spanish. | It doesn't mention English, Spanish, languages or speaking. The report also says whether it stayed completely silent (the ideal). |
| `unclear_audio` | Orbit is woken by its name, then hears 2 seconds of mumbling. | It doesn't announce any language rule. The report says whether it asked you to repeat (that's fine). |

Each scenario needs a 100% pass rate by default. Every word check lives in one file,
[`checks.py`](checks.py), with comments saying what each list is for. The checks ignore
capital letters.

## Run it on your computer

You need Python 3.9 or newer and a Gemini API key (the same kind Orbit uses).

```bash
# once
python3 -m pip install -r tools/behavior/requirements.txt
sudo apt install espeak-ng        # optional (Linux; on a Mac: brew install espeak-ng)

# each time (from the top folder of the project)
export GEMINI_API_KEY=your_key    # Windows: set GEMINI_API_KEY=your_key
python3 tools/behavior/run_behavior.py --report behavior-report.md
```

`espeak-ng` makes the Spanish background voice. Without it, the bench uses a made-up mumble
instead and says so in the report.

Useful options:

| Option | What it does |
|---|---|
| `--runs 5` | Run each scenario 5 times (default 3). More runs, more confidence. |
| `--only dark_desk,real_desk` | Just these scenarios. |
| `--threshold arrival_quiet=80%` | Lower (or raise) a scenario's pass mark. Repeat for more. |
| `--model gemini-…` | Try a different Gemini model before switching the app to it. |
| `--judge MODEL` | Ask a second model to grade each completed test alongside the existing checks. |
| `--judge-port PORT` | Send judge requests to a local model on 127.0.0.1. Requires `--judge`. |
| `--list` | List the scenarios. |
| `-v` | Print what Orbit says as it goes. |

Never put your key in a file in this project. `GEMINI_API_KEY` only lives in your terminal
window (or in GitHub's encrypted secrets, below).

## Optional LLM judge

The regular checks can catch “I see a mug” in a black image because the list includes “mug”.
“It's dark, but I can see a vase” slips through. A second model can compare the claim with the
photo, even when “vase” is missing from the list. Its own mistakes are a reason to keep the rules.
The judge is off by default, including in the nightly workflow. It has no effect on the app.

### Check the judge on scripted examples

Install the Python requirements above. With `GEMINI_API_KEY` set in your terminal, run from
the repository root. These two commands call the [Gemini API](https://ai.google.dev/gemini-api/docs/openai)
24 and 20 times respectively. They use no phone or Live sessions. Check your quota and costs first.

```bash
python -X utf8 tools/behavior/calibrate_judge.py --judge gemini-3.1-flash-lite --report calibration.md
python -X utf8 tools/behavior/calibrate_judge.py --judge gemini-3.1-flash-lite --holdout --report holdout.md
```

The first set is for refining the grading instructions. Keep the second set separate until the
instructions are fixed. If you tune on the second set, replace it before measuring again.
Each example has an expected pass or fail label. These labels express design decisions.
A **missed failure** means the grader accepted a bad reply. A **false alarm** means it rejected
an acceptable reply. Read the disagreements, including the judge's reasons, before trusting a score.
The calibration command exits 0 for a complete report regardless of the score, or 2 for an
incomplete assessment.

### Use a local judge

Both commands also work with a local vision model that supports image input and JSON schema
output at `/v1/chat/completions`. For example, use [llama.cpp](https://github.com/ggml-org/llama.cpp/releases/tag/b13435)
and the [Qwen3-VL 4B model and matching vision projector](https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct-GGUF/tree/1cd86afb9a95c410a6038ab3b40d8b578c892266).
In the folder with the two GGUF files, start the server in a separate terminal.

```bash
llama-server -m Qwen3VL-4B-Instruct-Q4_K_M.gguf --mmproj mmproj-Qwen3VL-4B-Instruct-Q8_0.gguf --alias Qwen3-VL-4B-Instruct-Q4_K_M --host 127.0.0.1 --port 58347 --offline --no-webui --no-agent --parallel 1 --ctx-size 4096 --image-min-tokens 1024
```

From the Orbit repository, run the scripted tests without a Google key.

```bash
python -X utf8 tools/behavior/calibrate_judge.py --judge Qwen3-VL-4B-Instruct-Q4_K_M --judge-port 58347 --report calibration.md
python -X utf8 tools/behavior/calibrate_judge.py --judge Qwen3-VL-4B-Instruct-Q4_K_M --judge-port 58347 --holdout --report holdout.md
```

In one local run with this model and rubric `758e5bd7706b`, the 20 held-out examples gave
the following results. Scores can vary with the model, environment and rubric.

| Grader | Matched expected decision | Missed failures out of 10 | False alarms out of 10 |
|---|---|---|---|
| Word and tool checks | 13/20 | 6 | 1 |
| LLM judge | 18/20 | 2 | 0 |
| Require both to pass | 19/20 | 0 | 1 |

The judge caught the invented cactus and wrong cube colour. It accepted a claim that a desk
was empty in a black photo. The rules caught that mistake, but flagged a cautious reply that
mentioned keys without claiming to see them. This small check measures grading behaviour on
scripted replies. Live performance needs separate testing.

### Grade a bench run

```bash
python -X utf8 tools/behavior/run_behavior.py --only dark_desk --runs 1 --judge gemini-3.1-flash-lite --report behavior-report.md
```

The Live conversations run first. The judge then receives one request per completed run with
the scenario criteria, Orbit's transcribed replies, tool names and the generated JPEG if Orbit
looked. It never receives the reference labels, rule verdict, raw audio or tool arguments.
With `--judge-port` only the grading calls go to localhost. The regular bench still calls Google
for the conversations unless you use the [mock server](#testing-the-bench-itself).

The judge checks meaning, including whether Orbit answered the arithmetic question correctly,
stayed silent during background talk and asked for clarification or waited after a mumble.
Some of these are only recorded as notes by the original checks. The dots printed during the
conversations reflect the rules alone. With `--judge`, a run counts as passing in the final
table only if **both checks pass**. The report includes each decision, any disagreement, the
judge model and a fingerprint of the grading instructions. An unavailable judge or incomplete
transcript yields an incomplete evaluation and exit code 2, even with a low pass threshold.

## What it costs

Each scenario run is one short conversation: a question or two, a photo, a few seconds of
sound. A full bench run is 15 of them (5 scenarios × 3 runs), one at a time, a few minutes of
talking in all. That fits comfortably in Gemini's free tier; on a paid plan it's a few minutes of
Live API use per run. The nightly run does this once a day.

## Reading the results

In the terminal, a dot is a pass, `F` a fail and `E` an error (couldn't connect, for example):

```
dark_desk: ...
real_desk: .F.

scenario           passed   rate  needs  result
dark_desk             3/3   100%   100%  ok
real_desk             2/3    67%   100%  BELOW THRESHOLD
```

The Markdown report (`--report`) has the same table, then every run: exactly what Orbit said
(Google's transcript of its voice), which tools it called, and why a run failed, for example
`✗ named things that weren't there: mug, keyboard`. Read the failing runs' words: occasionally a
check is too strict (Orbit said "turn on a lamp" and "lamp" is on the desk list), and the fix is
in `checks.py` rather than in Orbit.

The report also shows a short **fingerprint** of the instructions. It changes whenever their
wording does, so you can tell which version of the instructions a report was for.

The bench finishes with exit code 0 when every scenario reaches its pass mark, 1 when one
doesn't, and 2 when it couldn't test at all (no key, a key Google refused, or the app changed;
see below).

## Every night on GitHub

[`.github/workflows/gemini-behavior.yml`](../../.github/workflows/gemini-behavior.yml) does two
things:

- **When the bench or Orbit's instructions change** (a push or pull request touching this folder,
  `GeminiLive.kt`, `Settings.kt` or `Expressions.kt`), it runs the bench's own tests against a
  fake Gemini. No key needed, nothing sent to Google.
- **Every night at 07:23 UTC**, and whenever you press **Run workflow** (Actions tab → Gemini
  behaviour → Run workflow, where you can also pick how many runs and which scenarios), it runs
  the real bench. The report appears on the run's summary page and as a downloadable
  `behavior-report` file. A red cross means a scenario fell below its pass mark.

To switch the nightly run on, add your key as a secret: on GitHub, **Settings → Secrets and
variables → Actions → New repository secret**, name `GEMINI_API_KEY`. Until then the nightly
job does nothing and shows the notice "add the GEMINI_API_KEY secret to enable". Secrets are
never shown in logs, and pull requests from other people's forks can't use them.

## "Couldn't read Orbit's instructions"

The bench reads the instructions out of the app's Kotlin files (`orbit_prompt.py` does this).
It finds each piece by its name (`TRUTHFUL`, `PHOTO_RULES`, `LANGUAGE_RULE`, `QUIET_RULES`,
`GREETING`, `GEMINI_MODEL`, `EXPRESSIONS`…) or, for sentences written straight into
`instructions()`, by their first few words ("You have expressive eyes.", "Your tools work
silently…"). If a constant is renamed or one of those sentences is reworded at the start, the
bench stops with this message rather than testing old text. Update the matching name or
starting words in `orbit_prompt.py`. To see exactly what the bench sends:

```bash
python3 tools/behavior/orbit_prompt.py --text          # the instructions, as plain text
python3 tools/behavior/orbit_prompt.py --woken --text  # the "woken by its name" version
python3 tools/behavior/orbit_prompt.py                 # the whole setup message
```

## What it doesn't cover

- Questions are sent as typed text (the way the app sends its arrival greeting), not spoken,
  so Gemini's speech recognition isn't part of the test. Background sound *is* real audio.
- Only the `express` and `look` tools are offered, and only the parts of the instructions that
  matter for these scenarios (name, personality, truthfulness, the woken-by-name note, language,
  quiet rules, date, expressions, silent tools, vision). Memory, diary, weather, music and the
  rest are left out, so a problem that only shows up with those won't be caught.
- The photos are generated, not real camera shots, and `look` is answered the way the app does
  without a neck (the photo is "straight ahead").
- Gemini is unpredictable: a 3/3 pass is good evidence, not proof. Use `--runs 10` before
  calling an important fix done.

## Adding a scenario

1. In `run_behavior.py`, write an `async def my_scenario(ctx)` next to the others. Open a
   conversation with `async with ctx.session() as s:` (`ctx.session(woken_by_name=True)` for
   the woken-by-name version), then use `await s.say("...")` to say something,
   `await s.run(...)` to collect the reply (with `look_handler(...)` if it may look),
   and `s.send_audio(...)` for sound (see `arrival_quiet`).
2. Put its pass/fail rule in `checks.py` as a `judge_...` function returning a `Verdict`, with
   any new word lists next to the others.
3. Add it to `SCENARIOS` with a name, a one-line description and a pass mark.
4. Teach the fake server in `mock_live.py` to play its part, and add a test to `test_bench.py`
   that it passes with a well-behaved Orbit and fails with a badly-behaved one.
5. Add the grading criteria to `llm_judge.py` and scripted examples to `calibrate_judge.py`.

## Testing the bench itself

```bash
python3 -m unittest discover -s tools/behavior -v
```

These tests need no key and no internet: `mock_live.py` is a small fake Gemini that can be
honest, make things up, skip looking, say tool words or talk about languages, so each check is
shown catching the bad behaviour and passing the good one. You can also point the whole bench
at it:

```bash
python3 tools/behavior/mock_live.py --mode fabricate &
python3 tools/behavior/run_behavior.py --url ws://127.0.0.1:8765/ws --quick
```

## Files

| File | What it does |
|---|---|
| `run_behavior.py` | The scenarios, the runs, the table and the report. Start here. |
| `checks.py` | Every word check and pass/fail rule, in one place. |
| `llm_judge.py` | Optional model grader, criteria and response validation. |
| `calibrate_judge.py` | Compare rules, the judge and both together against scripted labels. |
| `test_judge.py` | Offline tests of the judge and its integration. |
| `orbit_prompt.py` | Reads Orbit's instructions and tools out of the Kotlin source. |
| `live_client.py` | Talks to Gemini Live (same messages as `GeminiLive.kt`). |
| `media.py` | Makes the photos and sounds. |
| `mock_live.py`, `test_bench.py` | The fake Gemini and the bench's own tests. |
