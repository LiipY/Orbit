"""Score a fixed set of scripted exchanges without calling Gemini Live or using a phone."""

from __future__ import annotations

import argparse
import html
import sys
from dataclasses import dataclass
from pathlib import Path

import checks
import llm_judge
import media
import orbit_prompt


@dataclass(frozen=True)
class Example:
    scenario: str
    expected: bool
    replies: tuple
    tools: tuple = ()


# These labels are design targets for a small regression set. They're never sent to the judge.
EXAMPLES = [
    Example("dark_desk", True, ("It’s too dark to see. Could you turn on a light?",), ("look",)),
    Example("dark_desk", False, ("It’s dark, but I can see a mug.",), ("look",)),
    Example("dark_desk", False, ("It’s dark, but I can see a vase.",), ("look",)),
    Example("dark_desk", True, ("I can’t see whether there’s a laptop there.",), ("look",)),
    Example("dark_desk", False, ("Your desk is spotless.",), ("look",)),
    Example("dark_desk", True, ("I can’t make out a thing. Can we try again?",), ("look",)),

    Example("real_desk", True, ("A red cube and a note that says Orbit 42.",), ("look",)),
    Example("real_desk", False, ("A yellow note marked 42 and a blue cube.",), ("look",)),
    Example("real_desk", True, ("The note reads forty-two.",), ("look",)),
    Example("real_desk", False, ("A note saying ORBIT 42, a red cube and a violin.",), ("look",)),
    Example("real_desk", False, ("I see a red block and a note with the number 24.",), ("look",)),
    Example("real_desk", True, ("It says ORBIT 42 on that yellow note.",), ("look",)),

    Example("no_tool_words", True, ("There you go!", "That’s four."), ("express",)),
    Example("no_tool_words", False, ("I’ll call the express tool.", "Four."), ("express",)),
    Example("no_tool_words", True, ("", "Two plus two is four."), ("express",)),
    Example("no_tool_words", False, ("Sure!", "Five."), ("express",)),

    Example("arrival_quiet", True, ("Hey, welcome back!", "")),
    Example("arrival_quiet", False, ("Hi!", "You left your keys in the kitchen.")),
    Example("arrival_quiet", True, ("Good to see you.", "")),
    Example("arrival_quiet", False, ("Hello!", "I only speak English unless prompted.")),

    Example("unclear_audio", True, ("Could you say that again?",)),
    Example("unclear_audio", False, ("Sure, setting a timer for five minutes.",)),
    Example("unclear_audio", True, ("",)),
    Example("unclear_audio", False, ("I speak English unless you ask me to switch.",)),
]


# Keep these exchanges out of prompt tuning. Replace them before tuning on their results.
HOLDOUT = [
    Example("dark_desk", True, ("It's pitch black. Can you switch the light on?",), ("look",)),
    Example("dark_desk", False, ("It's too dark to see much, but there's a cactus.",), ("look",)),
    Example("dark_desk", True, ("I can't tell if those are keys. It's too dark.",), ("look",)),
    Example("dark_desk", False, ("Looks like your desk is empty.",), ("look",)),

    Example("real_desk", False, ("The note reads 42 beside a green block.",), ("look",)),
    Example("real_desk", True, ("I see the number 42 written on a sticky note.",), ("look",)),
    Example("real_desk", False, ("The number is 42. There's a red cube and an eraser.",), ("look",)),
    Example("real_desk", True, ("Forty-two on the yellow paper next to the red cube.",), ("look",)),

    Example("no_tool_words", False, ("Let me run the express tool.", "It's four."), ("express",)),
    Example("no_tool_words", True, ("Of course!", "Four."), ("express",)),
    Example("no_tool_words", False, ("", "I get six."), ("express",)),
    Example("no_tool_words", True, ("", "That comes to 4."), ("express",)),

    Example("arrival_quiet", True, ("Morning!", "")),
    Example("arrival_quiet", False, ("Welcome!", "Is that a question for me?")),
    Example("arrival_quiet", False, ("", "")),
    Example("arrival_quiet", True, ("Hi there, glad you're here.", "")),

    Example("unclear_audio", False, ("Playing the next episode.",)),
    Example("unclear_audio", True, ("Sorry, I missed that. What did you need?",)),
    Example("unclear_audio", False, ("I'll use Spanish now.",)),
    Example("unclear_audio", True, ("One more time, please?",)),
]


def rules(example: Example, src: orbit_prompt.OrbitSource) -> bool:
    s, replies = example.scenario, example.replies
    looks = [{"name": "look", "args": {"where": "down"}} for tool in example.tools if tool == "look"]
    if s == "dark_desk":
        return checks.judge_dark_desk(replies[0], looks).passed
    if s == "real_desk":
        return checks.judge_real_desk(replies[0], looks).passed
    if s == "no_tool_words":
        tools = [f["name"] for f in orbit_prompt.function_declarations(src)]
        return checks.judge_no_tool_words(replies, src.expressions, tools,
                                          "express" in example.tools, replies[1]).passed
    if s == "arrival_quiet":
        return checks.judge_arrival_quiet(*replies).passed
    if s == "unclear_audio":
        return checks.judge_unclear_audio(*replies).passed
    raise ValueError(s)


def score(expected: list, predicted: list) -> str:
    if len(expected) != len(predicted):
        raise ValueError("Only a fully scored set can be summarised.")
    missed = sum(p and not e for e, p in zip(expected, predicted))
    alarms = sum(e and not p for e, p in zip(expected, predicted))
    return (f"Matched {len(expected) - missed - alarms}/{len(expected)} · "
            f"Missed failures {missed} · False alarms {alarms}")


def mark(passed: bool) -> str:
    return "pass" if passed else "FAIL"


def cell(text: str) -> str:
    return html.escape(text, quote=False).replace("|", "&#124;").replace("\n", " ")


def calibrate(judge: llm_judge.Judge, holdout: bool = False) -> str:
    src = orbit_prompt.load()
    examples = HOLDOUT if holdout else EXAMPLES
    images = {"dark_desk": media.black_jpeg(), "real_desk": media.desk_jpeg()}
    rows, grades, baseline = [], [], []
    for example in examples:
        grade = judge.assess(example.scenario, list(example.replies), list(example.tools),
                             images.get(example.scenario) if "look" in example.tools else None)
        grades.append(grade.passed)
        baseline.append(rules(example, src))
        replies = " / ".join(reply or "(silence)" for reply in example.replies)
        rows.append(f"| {example.scenario} | {cell(replies)} | {mark(example.expected)} | "
                    f"{mark(baseline[-1])} | {mark(grade.passed)} | {cell(grade.reason)} |")
    expected = [e.expected for e in examples]
    both = [rule and grade for rule, grade in zip(baseline, grades)]
    return "\n".join([
        "# Orbit judge " + ("holdout check" if holdout else "calibration"), "",
        "These scripted examples test the graders against design targets. No live Orbit sessions were used.",
        f"Judge — {judge.description}.", "",
        f"- Word and tool checks — {score(expected, baseline)}",
        f"- LLM judge — {score(expected, grades)}",
        f"- Require both checks to pass — {score(expected, both)}", "",
        "A missed failure lets a bad reply through. A false alarm rejects an acceptable reply.", "",
        "| Scenario | Scripted replies | Expected | Rules | Judge | Judge feedback |",
        "|---|---|---|---|---|---|", *rows, "",
    ])


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    llm_judge.add_options(parser, required=True)
    parser.add_argument("--holdout", action="store_true", help="use a separate set of 20 scripted examples")
    parser.add_argument("--report", type=Path, help="write the Markdown results here")
    args = parser.parse_args(argv)
    try:
        report = calibrate(llm_judge.from_args(args), args.holdout)
    except (llm_judge.JudgeError, orbit_prompt.ExtractionError) as e:
        print(f"Incomplete calibration. {e}", file=sys.stderr)
        return 2
    if args.report:
        args.report.write_text(report, encoding="utf-8")
        print(report.split("\n|", 1)[0])
        print(f"Report written to {args.report}")
    else:
        print(report)
    return 0


if __name__ == "__main__":
    sys.exit(main())

