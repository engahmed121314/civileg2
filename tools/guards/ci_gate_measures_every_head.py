#!/usr/bin/env python3
"""Fail when the merge gate can read green on a head that ran nothing, or on a job that never ran.

Two rows sat open for a month on one defect: a run that reads green without doing the work. A pull
request that touched only markdown fired no workflow at all, so its head carried no checks and no
gate, and the checks list said nothing - which reads as clean rather than as ungated. And a job that
completes as skipped is not a success, but a gate that only looks for failures reads a run of five
greens and one skip as green.

Both are fixed in the workflow today. This is the guard that keeps them fixed, because neither fix is
visible from the outside: a paths-ignore entry and a missing line in a shell loop both look like
nothing at all on the checks list, which is exactly why they cost a month.

What is checked, in every workflow that names a CI Gate job:

1. The pull_request trigger carries no path filter that can keep a change out of the run. .gitignore
   is the one entry allowed, because it changes no build input. Any other entry means a pull request
   touching only those files gets no run, no checks and no gate.
2. The gate runs whatever the other jobs did (`if: always()`) and needs every job in the file except
   itself and the summary table.
3. The gate reads each required job's result. A job in `needs` that the gate never loops over is not
   gated - it is a check nobody reads, which is the shape that let a run read green on five of six.
4. A skipped job is not a pass: the gate's result case has no branch that accepts `skipped`, it has a
   `cancelled` branch (a superseded run is judged by the green run that replaced it), and its
   catch-all sets `failed`.

This reads the workflow as text rather than through a YAML parser, because the tree carries no YAML
parser and a guard that needs one installed is a guard that gets skipped. The reading is
indentation-based and narrow on purpose: it understands the shapes android.yml uses and it FAILS when
it cannot find what it was asked to read, rather than passing over a file it did not understand. A
guard that cannot tell "nothing found" from "nothing looked" is not a guard.

What this cannot measure, and does not pretend to:

- Whether CI Gate is a required check in the repository's branch protection. A gate that is not required
  can be ignored by a press, and that setting lives in the repository, not in a file in the tree.
- Whether a workflow that never starts - a YAML error, a queue outage, a disabled Actions - reports
  anything at all. Nothing in the tree runs in that case, so nothing in the tree can say so.
- Whether the jobs themselves do their work. This checks that the gate reads them, not what they prove.

A reformat is not a failure: comments, a reordered jobs block, an inline path list, a gate job id renamed
with its name kept, and `always()` written as an expression all pass, and the job indent is read from the
file rather than assumed. When it cannot find what it was asked to read it says which thing it could not
find - the file, the trigger, the gate job, the case block - because a parse failure a reader cannot act
on is a guard somebody deletes instead of fixing.

Usage:
    ci_gate_measures_every_head.py [--root <repo>]
"""
import pathlib
import re
import sys

GATE_NAME = "CI Gate"
# The summary job prints a table for a reader and decides nothing, so it is not a gate input.
SUMMARY_JOBS = {"summary"}
SUMMARY_NAMES = {"Build Summary"}
# The only path filter a pull_request trigger may carry. It changes no build input, so skipping the
# run on it skips nothing; every other entry is a change that could reach a build unverified.
ALLOWED_IGNORE = {".gitignore"}

ARM = re.compile(r"^\s*([A-Za-z0-9_.*|\"'-]+)\)\s*(.*)$")


def code(line):
    """The line without its trailing comment, and its indent. Quoted '#' is not handled: no value in
    this workflow contains one, and a guard that guesses is worse than one that says so."""
    cut = line.find(" #")
    body = line if cut < 0 else line[:cut]
    return body.rstrip(), len(body) - len(body.lstrip())


def children(lines, start):
    """(index, line) for the block under lines[start], stopping at the next key at or above its indent."""
    _, base = code(lines[start])
    out = []
    for i in range(start + 1, len(lines)):
        body, indent = code(lines[i])
        if not body.strip():
            continue
        if indent <= base and not body.lstrip().startswith("-"):
            break
        out.append((i, lines[i]))
    return out


def list_after(lines, start):
    """The entries of a key whose value is an inline [a, b] list or a block of '- a' lines."""
    body, indent = code(lines[start])
    value = body.split(":", 1)[1].strip()
    if value.startswith("["):
        inner = value.strip("[]").strip()
        return [entry.strip().strip("'\"") for entry in inner.split(",") if entry.strip()]
    out = []
    for _, line in children(lines, start):
        stripped = line.strip()
        if stripped.startswith("-"):
            out.append(stripped[1:].strip().strip("'\""))
    return out


def find_key(lines, key, start=0, end=None, indent=None):
    """The index of the first 'key:' line, optionally at one exact indent."""
    pattern = re.compile(r"^\s*" + re.escape(key) + r":")
    for i in range(start, len(lines) if end is None else end):
        body, ind = code(lines[i])
        if not pattern.match(body):
            continue
        if indent is not None and ind != indent:
            continue
        return i
    return -1


def trigger_problems(lines, name):
    on = find_key(lines, "on", indent=0)
    if on < 0:
        return ["%s: no top-level 'on:' block, so this guard cannot tell what triggers the workflow" % name]
    jobs_at = find_key(lines, "jobs", indent=0)
    end = jobs_at if jobs_at > on else len(lines)
    pr = find_key(lines, "pull_request", start=on + 1, end=end)
    if pr < 0:
        return ["%s: no pull_request trigger, so a pull request never runs the gate at all" % name]
    problems = []
    for key in ("paths", "paths-ignore"):
        i = find_key(lines, key, start=pr + 1, end=end)
        if i < 0:
            continue
        for entry in list_after(lines, i):
            if entry not in ALLOWED_IGNORE:
                problems.append(
                    "%s: pull_request carries %s entry %r, so a pull request touching only that runs "
                    "nothing - no checks, no gate, and a head that reads clean because nothing ran"
                    % (name, key, entry))
    return problems


def job_blocks(lines):
    """(id, first_index, block_lines) for every job in the file, in order.

    The indent of a job id is read from the file rather than assumed to be two spaces, so a reindent is
    a reformat and not a parse failure. Everything below a job id is read by indentation relative to it.
    """
    jobs_at = find_key(lines, "jobs", indent=0)
    if jobs_at < 0:
        return []
    job_indent = None
    for line in lines[jobs_at + 1:]:
        body, indent = code(line)
        if body.strip() and not body.strip().startswith("#"):
            job_indent = indent
            break
    if job_indent is None:
        return []
    key = re.compile(r"^ {%d}([A-Za-z0-9_.-]+):\s*(?:#.*)?$" % job_indent)
    out = []
    for i in range(jobs_at + 1, len(lines)):
        match = key.match(lines[i])
        if not match:
            continue
        block = []
        for j in range(i + 1, len(lines)):
            if key.match(lines[j]) or (code(lines[j])[1] == 0 and code(lines[j])[0].strip()):
                break
            block.append(lines[j])
        out.append((match.group(1), i, block))
    return out


def is_summary(job_id, block):
    """True for the job that prints the summary table, which the gate does not need."""
    return job_id in SUMMARY_JOBS or name_of(block) in SUMMARY_NAMES


def name_of(block):
    for line in block:
        body, _ = code(line)
        if body.strip().startswith("name:"):
            return body.split(":", 1)[1].strip().strip("'\"")
    return ""


def case_arms(script_lines):
    """The arms of the outer `case "$result" in`, as (patterns, body_lines)."""
    start = -1
    for i, line in enumerate(script_lines):
        if 'case "$result" in' in line:
            start = i
            break
    if start < 0:
        return None
    depth = 0
    arms = []
    current = None
    for line in script_lines[start:]:
        stripped = line.strip()
        if re.match(r"^case\b", stripped):
            depth += 1
            if depth > 1:
                if current is not None:
                    current[1].append(line)
                continue
            continue
        if stripped.startswith("esac"):
            depth -= 1
            if depth == 0:
                break
            if current is not None:
                current[1].append(line)
            continue
        if depth == 1:
            match = ARM.match(line)
            if match:
                patterns = [p.strip().strip("'\"") for p in match.group(1).split("|")]
                current = (patterns, [match.group(2)])
                arms.append(current)
                continue
        if current is not None:
            current[1].append(line)
    return arms


def gate_problems(lines, name, jobs):
    problems = []
    gate = None
    for job_id, _, block in jobs:
        if name_of(block) == GATE_NAME:
            gate = (job_id, block)
            break
    if gate is None:
        return ["%s: no job named %r, so nothing decides whether a head is safe to press" % (name, GATE_NAME)]
    gate_id, block = gate

    gate_if = ""
    for line in block:
        body, _ = code(line)
        if body.strip().startswith("if:"):
            gate_if = body.split(":", 1)[1].strip()
            break
    if "always()" not in gate_if:
        problems.append("%s: the %s job runs only when its needs succeeded (%r), so a failed or skipped job "
                        "leaves no gate on the run at all" % (name, GATE_NAME, gate_if or "no if:"))

    needs = []
    needs_at = -1
    for i, line in enumerate(block):
        body, _ = code(line)
        if body.strip().startswith("needs:"):
            needs_at = i
            break
    if needs_at < 0:
        problems.append("%s: the %s job declares no needs:, so it gates nothing" % (name, GATE_NAME))
    else:
        # The needs: line lives in the job block; re-read it with the file-level helper's logic.
        body, indent = code(block[needs_at])
        value = body.split(":", 1)[1].strip()
        if value.startswith("["):
            needs = [e.strip().strip("'\"") for e in value.strip("[]").split(",") if e.strip()]
        else:
            for line in block[needs_at + 1:]:
                stripped = line.strip()
                if stripped.startswith("-"):
                    needs.append(stripped[1:].strip().strip("'\""))
                elif stripped:
                    break

    required = [job_id for job_id, _, b in jobs if job_id != gate_id and not is_summary(job_id, b)]
    missing = [job_id for job_id in required if job_id not in needs]
    if missing:
        problems.append("%s: %s does not need %s, so those jobs can fail and the gate still passes"
                        % (name, GATE_NAME, ", ".join(missing)))
    unknown = [job_id for job_id in needs if job_id not in [j for j, _, _ in jobs]]
    if unknown:
        problems.append("%s: %s needs %s, which is not a job in this file"
                        % (name, GATE_NAME, ", ".join(unknown)))

    script = []
    run_at = -1
    for i, line in enumerate(block):
        body, _ = code(line)
        if body.strip().startswith("run: |"):
            run_at = i
            break
    if run_at < 0:
        problems.append("%s: the %s job has no run: block, so it decides nothing" % (name, GATE_NAME))
        return problems
    base_indent = code(block[run_at])[1]
    for line in block[run_at + 1:]:
        body, indent = code(line)
        if body.strip() and indent <= base_indent:
            break
        script.append(line)

    # 3. Every required job is read by the gate's own loop.
    for job_id in required:
        if not any(re.match(r'^\s*"%s\|' % re.escape(job_id), line) for line in script):
            problems.append("%s: %s needs %s but never reads its result, so that job is a check nobody looks at"
                            % (name, GATE_NAME, job_id))

    # 4. A skipped job is not a pass.
    arms = case_arms(script)
    if arms is None:
        problems.append("%s: the %s job has no case over the job results, so this guard cannot tell what it "
                        "accepts" % (name, GATE_NAME))
        return problems
    for patterns, body in arms:
        if "skipped" in patterns:
            problems.append("%s: %s accepts a skipped job as a pass, and a skipped job ran nothing"
                            % (name, GATE_NAME))
        if patterns == ["*"] and not any("failed=" in line for line in body):
            problems.append("%s: %s's catch-all arm does not set failed, so an unhandled result passes"
                            % (name, GATE_NAME))
    if not any("cancelled" in patterns for patterns, _ in arms):
        problems.append("%s: %s has no cancelled arm, so a superseded run is judged without asking whether a "
                        "green run of it exists on this head" % (name, GATE_NAME))
    if not any(patterns == ["*"] for patterns, _ in arms):
        problems.append("%s: %s has no catch-all arm, so a result it does not name falls through as a pass"
                        % (name, GATE_NAME))
    return problems


def workflow_problems(path):
    name = str(path)
    if not path.is_file():
        return ["%s: no workflow file, so nothing was measured" % name]
    lines = path.read_text(encoding="utf-8").splitlines()
    jobs = job_blocks(lines)
    if not jobs:
        return ["%s: no jobs: block, so nothing was measured" % name]
    if not any(name_of(block) == GATE_NAME for _, _, block in jobs):
        return ["%s: no job named %r, so nothing decides whether a head is safe to press" % (name, GATE_NAME)]
    return trigger_problems(lines, name) + gate_problems(lines, name, jobs)


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    root = pathlib.Path(".").resolve()
    while argv:
        flag = argv.pop(0)
        if flag == "--root" and argv:
            root = pathlib.Path(argv.pop(0)).resolve()
        else:
            print("usage: ci_gate_measures_every_head.py [--root <repo>]")
            return 2

    workflow = root / ".github" / "workflows" / "android.yml"
    problems = workflow_problems(workflow)
    if problems:
        for problem in problems:
            print(problem)
        print("ci gate: %d problem(s) - a green from this workflow does not mean the jobs ran" % len(problems))
        return 1

    lines = workflow.read_text(encoding="utf-8").splitlines()
    jobs = job_blocks(lines)
    required = [job_id for job_id, _, block in jobs if name_of(block) != GATE_NAME and not is_summary(job_id, block)]
    print("ci gate: %d required job(s) (%s), every one read by the gate; a skipped job fails it; the "
          "pull_request trigger excludes nothing but %s"
          % (len(required), ", ".join(required), ", ".join(sorted(ALLOWED_IGNORE))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
