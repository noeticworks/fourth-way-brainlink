"""The Research verdict: is the forehead signal different while the sensing is asked for?

  py -3.12 pc/research.py [folder ...] [--out data] [--relabellings 1000]

Needs numpy. Defaults to recordings/old-app and recordings/v2. Writes data/research.json.
Each fold screens features and fits its Ridge model on training sessions alone.
"""
import argparse
import json
import math
import subprocess
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import page  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent


def tables(folders):
    """One table per session, preferring usable, then complete, then later filenames."""
    folders = [str(f) for f in folders if Path(f).is_dir()]
    if not folders:
        return []
    r = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(page.engine()), page.PACKAGE + ".Cli", "research", *folders],
                       capture_output=True)
    if r.returncode:
        sys.exit("the engine failed:\n" + (r.stdout + r.stderr).decode("utf-8", "replace"))
    found = {}
    for line in r.stdout.decode("utf-8").splitlines():
        table = json.loads(line)
        usable = table["fault"] is None and len({w["condition"] for w in table["windows"]}) == 2
        rank = usable, table["fault"] != "incomplete_recording", table["name"] + ".jsonl"
        if table["id"] not in found or rank > found[table["id"]][0]:
            found[table["id"]] = rank, table
    return [table for _, table in found.values()]


def session(table):
    """Keep both sides of a randomized pair or neither, even for externally supplied tables."""
    ws = [dict(w, session_id=table["id"], public={}) for w in table["windows"]]
    paired = {w["pair"] for w in ws if w["condition"] == "effort"} & {w["pair"] for w in ws if w["condition"] == "usual"}
    ws = [w for w in ws if w["pair"] in paired]
    left_out = Counter(table["left_out"])
    if len(ws) < len(table["windows"]):
        left_out["unpaired_stretch"] += len(table["windows"]) - len(ws)
    return {
        "id": table["id"], "name": table["name"], "kind": table["kind"], "fault": table["fault"], "blocks": table["blocks"],
        "windows": ws,
        "pairs": [dict(p, session_id=table["id"]) for p in table["pairs"]],
        "left_out": left_out, "pair_drops": Counter(table["pair_drops"]), "catches_in": Counter(table["catches_in"]),
    }


GATE_MIN_BALANCED_ACC = 0.65
GATE_MIN_CLASS_RECALL = 0.55
GATE_MIN_COVERAGE = 0.50
RESEARCH_WINDOW_MS = 10_000
RESEARCH_SETTLE_MS = 15_000               # nothing from the first seconds of a stretch: the signal, and settling in
RESEARCH_FIRST_CHECK_SESSIONS = 4
RESEARCH_PROVISIONAL_SESSIONS = 3
RESEARCH_ABSTAIN_MARGIN = 0.15
RESEARCH_GATE_P = 0.05
RESEARCH_STEP2_MIN_PAIRS = 20
RESEARCH_STEP2_MIN_SESSIONS = 6  # smallest S with 2 / 2**S <= .05
RESEARCH_FOOTPRINT_MIN_PAIRS = 6
RESEARCH_PERMUTATIONS = 1000
RESEARCH_SEED = 20261129
RESEARCH_MIN_PRESENT = 0.80
RESEARCH_L2 = 16.0          # stronger Ridge penalty across 22 collinear forehead features to curb null overconfidence
RESEARCH_FEATURE_GROUPS = (
    ("rhythm", ("rhythm_theta", "rhythm_low_alpha", "rhythm_high_alpha", "rhythm_low_beta", "rhythm_high_beta",
                "raw_alpha_theta", "raw_beta_alpha", "raw_engagement", "raw_iaf_hz")),
    ("eyes", ("raw_rel_delta", "slow_events_10s", "blinks_10s", "raw_artifact_frac", "raw_rms")),
    ("tension", ("raw_emg_ratio", "rhythm_low_gamma", "emg_proxy", "grind_frac")),
    ("head", ("head_motion_mean", "head_pitch_std", "head_yaw_std", "head_roll_std")),
)
RESEARCH_FEATURES = tuple(name for _, names in RESEARCH_FEATURE_GROUPS for name in names)
RESEARCH_GROUP_OF = {name: group for group, names in RESEARCH_FEATURE_GROUPS for name in names}


def _fit_logreg(X, y, l2=2.0, steps=240, lr=0.12):
    mu = np.mean(X, axis=0)
    sd = np.std(X, axis=0)
    sd = np.where(sd < 1e-6, 1.0, sd)
    Xn = (X - mu) / sd
    n_pos = max(1.0, float(np.sum(y == 1)))
    n_neg = max(1.0, float(np.sum(y == 0)))
    sw = np.where(y == 1, len(y) / (2.0 * n_pos), len(y) / (2.0 * n_neg))
    w = np.zeros(Xn.shape[1], dtype=np.float64)
    b = 0.0
    for _ in range(steps):
        z = np.clip(Xn @ w + b, -15.0, 15.0)
        p = 1.0 / (1.0 + np.exp(-z))
        err = (p - y) * sw
        gw = (Xn.T @ err) / len(y) + (l2 / len(y)) * w
        gb = float(np.mean(err))
        w -= lr * gw
        b -= lr * gb
    return mu, sd, w, b


def _research_scaler(blocks=(), pairs=()):
    """Weight Step 1 blocks equally, or pool both sides of Step 2 presses within one session."""
    def finite(v):
        return isinstance(v, (int, float)) and math.isfinite(v)

    if pairs:
        blocks = [[d for p in pairs for d in (p.get("lost"), p.get("held")) if d is not None]]
    stats = {}
    for name in RESEARCH_FEATURES:
        groups = [[float(d[name]) for d in block if finite(d.get(name))] for block in blocks]
        if pairs:
            groups[0].sort()  # Same summation order even when the labels swap.
        means = [sum(v) / len(v) for v in groups if v]
        if not means:
            continue
        values = [v for group in groups for v in group]
        centre = sum(means) / len(means)
        stats[name] = (centre, math.sqrt(sum((v - centre) ** 2 for v in values) / len(values)))

    def scaled(features):
        return {name: (float(features[name]) - centre) / spread if spread > 1e-9 else 0.0
                for name, (centre, spread) in stats.items() if finite(features.get(name))}
    return scaled


def _normalise_research_session(session):
    blocks = defaultdict(list)
    for w in session["windows"]:
        blocks[w["block"]].append(w["features"])
    scaled = _research_scaler(blocks=blocks.values())
    for w in session["windows"]:
        w["z"] = scaled(w["features"])
    for pair in session["pairs"]:
        for side in ("lost", "held"):
            if pair.get(side) is not None:
                pair[side + "_z"] = scaled(pair[side])


def _research_features(rows, names=RESEARCH_FEATURES):
    """The features present in most of these rows (a list of z dicts) that are not the same everywhere."""
    chosen = []
    for name in names:
        values = [z[name] for z in rows if name in z]
        if len(values) >= RESEARCH_MIN_PRESENT * len(rows) and values and max(values) - min(values) > 1e-9:
            chosen.append(name)
    return chosen


def _matrix(rows, features):
    """A missing value becomes 0, which after the z-score is the session's own middle."""
    return np.array([[z.get(f, 0.0) for f in features] for z in rows], dtype=np.float64)


def _sigmoid(z):
    return 1.0 / (1.0 + np.exp(-np.clip(z, -15.0, 15.0)))


def _fit_logreg_many(X, Y, l2=2.0, steps=240, lr=0.12):
    """Vectorized _fit_logreg with one column of labels per relabelling."""
    mu = np.mean(X, axis=0)
    sd = np.std(X, axis=0)
    sd = np.where(sd < 1e-6, 1.0, sd)
    Xn = np.ascontiguousarray((X - mu) / sd)
    Xt = np.ascontiguousarray(Xn.T)
    n = len(X)
    ones = Y.sum(axis=0)
    SW = np.where(Y == 1.0, n / (2.0 * np.maximum(1.0, ones)), n / (2.0 * np.maximum(1.0, n - ones)))
    W = np.zeros((X.shape[1], Y.shape[1]), dtype=np.float64)
    b = np.zeros(Y.shape[1], dtype=np.float64)
    work = np.empty(Y.shape, dtype=np.float64)
    for _ in range(steps):
        np.matmul(Xn, W, out=work)
        work += b
        np.clip(work, -15.0, 15.0, out=work)
        np.negative(work, out=work)
        np.exp(work, out=work)
        work += 1.0
        np.reciprocal(work, out=work)          # the answer of the model, between 0 and 1
        work -= Y
        work *= SW                             # the weighted error
        W -= lr * ((Xt @ work) / n + (l2 / n) * W)
        b -= lr * work.mean(axis=0)
    return mu, sd, W, b


def _folds(groups):
    return [(held, np.flatnonzero(groups != held), np.flatnonzero(groups == held)) for held in sorted(set(groups.tolist()))]


def _loso_rows(rows, y, folds, keep_models=False, l2=RESEARCH_L2, names=RESEARCH_FEATURES, min_features=2):
    """For every row, the answer of a model whose features and weights were chosen without that row's session."""
    probs = np.full(len(y), np.nan)
    models = {}
    for held, train, test in folds:
        train_rows = [rows[i] for i in train]
        fold_features = _research_features(train_rows, names)
        if len(test) == 0 or len(np.unique(y[train])) < 2 or len(fold_features) < min_features:
            continue
        X_train = _matrix(train_rows, fold_features)
        X_test = _matrix([rows[i] for i in test], fold_features)
        mu, sd, w, b = _fit_logreg(X_train, y[train], l2=l2)
        probs[test] = _sigmoid(((X_test - mu) / sd) @ w + b)
        if keep_models:
            models[held] = (fold_features, mu, sd, w, b)
    return probs, models


def _score(probs, y, margin=0.0):
    """Balanced accuracy over the rows the model decided on; None when a class has no decided row."""
    seen = ~np.isnan(probs)
    decided = seen & (np.abs(np.nan_to_num(probs, nan=0.5) - 0.5) >= margin)
    ones, zeros = decided & (y == 1.0), decided & (y == 0.0)
    if not ones.any() or not zeros.any():
        return None
    recall_one = float(np.mean(probs[ones] >= 0.5))
    recall_zero = float(np.mean(probs[zeros] < 0.5))
    return {
        "balanced_acc": 0.5 * (recall_one + recall_zero),
        "recall_one": recall_one,
        "recall_zero": recall_zero,
        "coverage": float(decided.sum()) / max(1, len(y)),
    }


def _gate_failures(gated, p_value):
    """The same limits as before (65%, 55% per class, 50% coverage), plus the test against chance."""
    failures = []
    if gated is None:
        failures.append({"gate": "decided_windows"})
    else:
        for gate, key, limit in (
            ("balanced_acc", "balanced_acc", GATE_MIN_BALANCED_ACC),
            ("recall_one", "recall_one", GATE_MIN_CLASS_RECALL),
            ("recall_zero", "recall_zero", GATE_MIN_CLASS_RECALL),
            ("coverage", "coverage", GATE_MIN_COVERAGE),
        ):
            if gated[key] < limit:
                failures.append({"gate": gate, "limit": limit, "value": round(gated[key], 4)})
    if p_value is None:
        failures.append({"gate": "randomisation_not_run"})
    elif p_value > RESEARCH_GATE_P:
        failures.append({"gate": "randomisation_p", "limit": RESEARCH_GATE_P, "value": round(p_value, 4)})
    return failures


def _relabelled_p_rows(rows, y, folds, unit_of_row, observed, n_perm, rng, l2=RESEARCH_L2, min_features=2):
    """Flip whole block pairs in Step 1 and whole sessions in Step 2. Scoring requires both labels."""
    if n_perm <= 0 or observed is None:
        return None
    units = int(unit_of_row.max()) + 1
    flips = rng.integers(0, 2, size=(units, n_perm)).astype(bool)
    Y = np.where(flips[unit_of_row], 1.0 - y[:, None], y[:, None])      # one column per round
    probs = np.full(Y.shape, np.nan)
    for _, train, test in folds:
        if len(test) == 0:
            continue
        train_rows = [rows[i] for i in train]
        fold_features = _research_features(train_rows)
        if len(fold_features) < min_features:
            continue
        ones = Y[train].sum(axis=0)
        both = np.flatnonzero((ones > 0) & (ones < len(train)))          # rounds whose training part holds both labels
        if len(both) == 0:
            continue
        X_train = _matrix(train_rows, fold_features)
        X_test = _matrix([rows[i] for i in test], fold_features)
        mu, sd, W, b = _fit_logreg_many(X_train, Y[train][:, both], l2=l2)
        probs[np.ix_(test, both)] = _sigmoid(((X_test - mu) / sd) @ W + b)
    seen = ~np.isnan(probs)
    is_one, is_zero = (Y == 1.0) & seen, (Y == 0.0) & seen
    with np.errstate(invalid="ignore", divide="ignore"):
        recall_one = ((probs >= 0.5) & is_one).sum(axis=0) / is_one.sum(axis=0)
        recall_zero = ((probs < 0.5) & is_zero).sum(axis=0) / is_zero.sum(axis=0)
        balanced = 0.5 * (recall_one + recall_zero)                      # not a number when a label got no answer
    valid = ~np.isnan(balanced)
    if not valid.any():
        return None
    return (int(np.sum(balanced[valid] >= observed - 1e-12)) + 1) / (int(valid.sum()) + 1)


def _research_step1(usable, n_perm, rng):
    """Step 1 for one kind of session: "effort" against "usual", always on a session not seen."""
    result = {"status": "collecting", "sessions": len(usable)}
    if len(usable) < RESEARCH_PROVISIONAL_SESSIONS:
        return result, None
    windows = [w for s in usable for w in s["windows"]]
    rows = [w["z"] for w in windows]
    y = np.array([1.0 if w["condition"] == "effort" else 0.0 for w in windows], dtype=np.float64)
    order = {s["id"]: i for i, s in enumerate(usable)}
    groups = np.array([order[w["session_id"]] for w in windows])
    folds = _folds(groups)
    probs, models = _loso_rows(rows, y, folds, keep_models=True, l2=RESEARCH_L2, min_features=2)
    plain = _score(probs, y)
    gated = _score(probs, y, RESEARCH_ABSTAIN_MARGIN)
    evaluated = int(len(np.unique(groups[~np.isnan(probs)])))
    if evaluated < RESEARCH_PROVISIONAL_SESSIONS or plain is None:
        result["reason"] = "too_few_signals" if evaluated < RESEARCH_PROVISIONAL_SESSIONS else "no_answer_for_one_of_the_two"
        return result, None

    by_stretch = defaultdict(list)
    for w, p in zip(windows, probs.tolist()):
        if not math.isnan(p):
            w["public"]["p"] = round(p, 3)
            by_stretch[(w["session_id"], w["block"], w["condition"])].append(p)
    stretches_right = sum(
        1 for (_, _, condition), ps in by_stretch.items() if (sum(ps) / len(ps) >= 0.5) == (condition == "effort")
    )

    pair_ids = {key: i for i, key in enumerate(sorted({(w["session_id"], w["pair"]) for w in windows}))}
    unit_of_row = np.array([pair_ids[(w["session_id"], w["pair"])] for w in windows])
    p_value = _relabelled_p_rows(rows, y, folds, unit_of_row, plain["balanced_acc"], n_perm, rng, l2=RESEARCH_L2, min_features=2)
    failures = _gate_failures(gated, p_value)

    by_group = {}
    for group, names in RESEARCH_FEATURE_GROUPS:
        group_probs, group_models = _loso_rows(rows, y, folds, keep_models=True, l2=RESEARCH_L2, names=names, min_features=1)
        group_score = _score(group_probs, y)
        if group_score is not None or np.any(~np.isnan(group_probs)):
            by_group[group] = {
                "signals": len({f for m in group_models.values() for f in m[0]}),
                "balanced_acc_all_windows": round(group_score["balanced_acc"], 4) if group_score else None,
            }

    desc_features = _research_features(rows)
    weights = _fit_logreg(_matrix(rows, desc_features), y, l2=RESEARCH_L2)[2] if len(desc_features) >= 2 else np.zeros(len(desc_features))
    signals = []
    for j, name in enumerate(desc_features):
        per_session = []
        for s in usable:
            effort = [w["z"][name] for w in s["windows"] if w["condition"] == "effort" and name in w["z"]]
            usual = [w["z"][name] for w in s["windows"] if w["condition"] == "usual" and name in w["z"]]
            if effort and usual:
                per_session.append(sum(effort) / len(effort) - sum(usual) / len(usual))
        if not per_session:
            continue
        effect = sum(per_session) / len(per_session)
        signals.append({
            "signal": name,
            "group": RESEARCH_GROUP_OF[name],
            # effort minus usual, in units of the spread inside a session
            "effect": round(effect, 3),
            "same_direction_sessions": sum(1 for d in per_session if d != 0 and (d > 0) == (effect > 0)),
            "sessions": len(per_session),
            "weight": round(float(weights[j]), 4),
        })
    signals.sort(key=lambda row: abs(row["effect"]), reverse=True)

    if evaluated < RESEARCH_FIRST_CHECK_SESSIONS:
        status = "provisional"
    else:
        status = "passed" if not failures else "not_passed"
    result.update({
        "status": status,
        "folds": evaluated,
        "windows": len(windows),
        "balanced_acc": round(gated["balanced_acc"], 4) if gated else None,
        "recall_effort": round(gated["recall_one"], 4) if gated else None,
        "recall_usual": round(gated["recall_zero"], 4) if gated else None,
        "coverage": round(gated["coverage"], 4) if gated else 0.0,
        "balanced_acc_all_windows": round(plain["balanced_acc"], 4),
        "stretches_right": stretches_right,
        "stretches": len(by_stretch),
        "randomisation_p": round(p_value, 4) if p_value is not None else None,
        "randomisations": n_perm,
        "gate_failures": failures,
        "by_signal_group": by_group,
        "signals": signals,
    })
    return result, {"models": models, "order": order}


def _research_footprint(usable, fitted, n_perm, rng):
    """Score the rise around each press with the Step 1 model trained without that session."""
    out = {"pairs": sum(len(s["pairs"]) for s in usable), "pairs_needed": RESEARCH_FOOTPRINT_MIN_PAIRS}
    if fitted is None:
        return out
    before, after, sess_sums = [], [], []
    for s in usable:
        model = fitted["models"].get(fitted["order"][s["id"]])
        if model is None or not s["pairs"]:
            continue
        fold_features, mu, sd, w, b = model
        lost = _sigmoid(((_matrix([p["lost_z"] for p in s["pairs"]], fold_features) - mu) / sd) @ w + b)
        held = _sigmoid(((_matrix([p["held_z"] for p in s["pairs"]], fold_features) - mu) / sd) @ w + b)
        before.extend(lost.tolist())
        after.extend(held.tolist())
        sess_sums.append(float(np.sum(held - lost)))
    out["pairs"] = len(before)
    if len(before) < RESEARCH_FOOTPRINT_MIN_PAIRS:
        return out
    rise = np.array(after) - np.array(before)
    observed = float(rise.mean())
    out.update({
        "mean_before_press": round(float(np.mean(before)), 4),
        "mean_after_press": round(float(np.mean(after)), 4),
        "rise": round(observed, 4),
        "pairs_that_rose": int(np.sum(rise > 0)),
    })
    if n_perm > 0:
        signs = rng.choice(np.array([-1.0, 1.0]), size=(n_perm, len(sess_sums)))
        perm_means = (signs @ np.array(sess_sums)) / len(rise)
        out["p_value"] = round(float((np.sum(perm_means >= observed - 1e-12) + 1) / (n_perm + 1)), 4)
    return out


def _research_step2(usable, n_perm, rng):
    """Step 2 for one kind: the seconds before a press ("lost") against the seconds after it ("held")."""
    pairs = sum(len(s["pairs"]) for s in usable)
    with_pairs = [s for s in usable if s["pairs"]]
    order = {s["id"]: i for i, s in enumerate(with_pairs)}
    drops = Counter()
    for s in usable:
        drops.update(s["pair_drops"])
    out = {
        "status": "collecting",
        "pairs": pairs, "pairs_needed": RESEARCH_STEP2_MIN_PAIRS,
        "sessions_with_pairs": len(order), "sessions_needed": RESEARCH_STEP2_MIN_SESSIONS,
        "presses_not_used": dict(drops),
    }
    if pairs < RESEARCH_STEP2_MIN_PAIRS or len(order) < RESEARCH_STEP2_MIN_SESSIONS:
        return out

    rows, session_of_row = [], []
    for s in with_pairs:
        scaled = _research_scaler(pairs=s["pairs"])
        for p in s["pairs"]:
            for side in ("held", "lost"):
                rows.append(scaled(p[side]) if p.get(side) is not None else p[side + "_z"])
                session_of_row.append(order[s["id"]])
    y = np.tile([1., 0.], pairs)
    groups = np.array(session_of_row)
    folds = _folds(groups)
    probs, _ = _loso_rows(rows, y, folds, l2=RESEARCH_L2, min_features=2)
    plain = _score(probs, y)
    gated = _score(probs, y, RESEARCH_ABSTAIN_MARGIN)
    evaluated = int(len(np.unique(groups[~np.isnan(probs)])))
    if evaluated < RESEARCH_STEP2_MIN_SESSIONS or plain is None:
        out["reason"] = "too_few_signals" if evaluated < RESEARCH_STEP2_MIN_SESSIONS else "no_answer_for_one_of_the_two"
        return out
    p_value = _relabelled_p_rows(rows, y, folds, groups, plain["balanced_acc"], n_perm, rng, l2=RESEARCH_L2, min_features=2)
    failures = _gate_failures(gated, p_value)

    signals = []
    paired = list(zip(rows[::2], rows[1::2]))
    for name in _research_features(rows):
        steps = [held[name] - lost[name] for held, lost in paired if name in held and name in lost]
        if not steps:
            continue
        signals.append({
            "signal": name,
            "group": RESEARCH_GROUP_OF[name],
            "after_minus_before": round(sum(steps) / len(steps), 3),
            "pairs_higher_after": sum(1 for d in steps if d > 0),
            "pairs": len(steps),
        })
    signals.sort(key=lambda row: abs(row["after_minus_before"]), reverse=True)

    out.update({
        "status": "passed" if not failures else "not_passed",
        "balanced_acc": round(gated["balanced_acc"], 4) if gated else None,
        "recall_held": round(gated["recall_one"], 4) if gated else None,
        "recall_lost": round(gated["recall_zero"], 4) if gated else None,
        "coverage": round(gated["coverage"], 4) if gated else 0.0,
        "balanced_acc_all_windows": round(plain["balanced_acc"], 4),
        "randomisation_p": round(p_value, 4) if p_value is not None else None,
        "randomisations": n_perm,
        "gate_failures": failures,
        "signals": signals,
    })
    return out


def _research_transfer(usable_by_kind):
    """Does what was learned in one kind of session hold in the other? Trained on all of one, asked about the other."""
    out = {}
    for source, target in (("A", "B"), ("B", "A")):
        train = [w for s in usable_by_kind[source] for w in s["windows"]]
        test = [w for s in usable_by_kind[target] for w in s["windows"]]
        key = source + "->" + target
        if len(usable_by_kind[source]) < 2 or len(usable_by_kind[target]) < 2:
            out[key] = {"status": "collecting"}
            continue
        features = _research_features([w["z"] for w in train])
        if len(features) < 2:
            out[key] = {"status": "collecting", "reason": "too_few_signals"}
            continue
        y_train = np.array([1.0 if w["condition"] == "effort" else 0.0 for w in train], dtype=np.float64)
        y_test = np.array([1.0 if w["condition"] == "effort" else 0.0 for w in test], dtype=np.float64)
        mu, sd, w_vec, b = _fit_logreg(_matrix([w["z"] for w in train], features), y_train, l2=RESEARCH_L2)
        probs = _sigmoid(((_matrix([w["z"] for w in test], features) - mu) / sd) @ w_vec + b)
        score = _score(probs, y_test)
        out[key] = {
            "status": "measured",
            "balanced_acc_all_windows": round(score["balanced_acc"], 4) if score else None,
            "train_sessions": len(usable_by_kind[source]),
            "test_sessions": len(usable_by_kind[target]),
            "test_windows": len(test),
        }
    return out


def analyze_research(sessions, n_perm=RESEARCH_PERMUTATIONS, seed=RESEARCH_SEED):
    """The research report: one part for sessions A (sensing, sitting), one for B (double attention)."""
    report = {
        "labels": "the instruction of each stretch (effort or usual); never a self-report",
        "window_s": RESEARCH_WINDOW_MS // 1000,
        "settle_s": RESEARCH_SETTLE_MS // 1000,
        "limits": {
            "balanced_acc": GATE_MIN_BALANCED_ACC,
            "recall_per_class": GATE_MIN_CLASS_RECALL,
            "coverage": GATE_MIN_COVERAGE,
            "randomisation_p": RESEARCH_GATE_P,
            "sessions_for_the_first_check": RESEARCH_FIRST_CHECK_SESSIONS,
        },
        "sessions_found": len(sessions),
        "kinds": {},
        "transfer": {},
    }
    usable_by_kind = {}
    for number, kind in enumerate(("A", "B")):
        mine = sorted((s for s in sessions if s["kind"] == kind), key=lambda s: (s.get("name", s["id"]), s["id"]))
        counted = [s for s in mine if s["fault"] is None]
        for s in counted:
            _normalise_research_session(s)
        usable = [s for s in counted if {w["condition"] for w in s["windows"]} == {"effort", "usual"}]
        usable_by_kind[kind] = usable
        not_usable = []
        for s in counted:
            missing = sorted({"effort", "usual"} - {w["condition"] for w in s["windows"]})
            if len(missing) == 1:
                not_usable.append({"id": s.get("name", s["id"]), "reason": "missing_one_condition", "condition": missing[0]})
            elif missing:
                reason = "unpaired_stretch" if s["left_out"].get("unpaired_stretch") else "no_clean_windows"
                not_usable.append({"id": s.get("name", s["id"]), "reason": reason})
        rng = np.random.default_rng(seed + number)

        left_out, catches = Counter(), Counter()
        for s in counted:
            left_out.update(s["left_out"])
            catches.update(s["catches_in"])
        first_check, fitted = _research_step1(usable, n_perm, rng)
        report["kinds"][kind] = {
            "sessions_completed": len(counted),
            "sessions_counted": len(usable),
            "sessions_needed": RESEARCH_FIRST_CHECK_SESSIONS,
            "sessions_not_counted": [{"id": s.get("name", s["id"]), "reason": s["fault"]} for s in mine if s["fault"]] + not_usable,
            "stretches": sum(len(s["blocks"]) for s in counted),
            "windows_effort": sum(1 for s in counted for w in s["windows"] if w["condition"] == "effort"),
            "windows_usual": sum(1 for s in counted for w in s["windows"] if w["condition"] == "usual"),
            "windows_left_out": dict(left_out),
            "presses": dict(catches),
            "first_check": first_check,
            "footprint_around_presses": _research_footprint(usable, fitted, n_perm, rng),
            "lost_against_held": _research_step2(usable, n_perm, rng),
        }
    report["transfer"] = _research_transfer(usable_by_kind)
    return report


RESEARCH_KIND_NAMES = {"A": "Α (αίσθηση, καθιστός)", "B": "Β (διπλή προσοχή, με ανάγνωση)"}
RESEARCH_FAULT_NAMES = {
    "test_run": "δοκιμαστική συνεδρία",
    "incomplete_recording": "ημιτελής καταγραφή σήματος",
    "stopped_before_the_end": "σταμάτησε πριν από το τέλος",
    "feedback_exposure": "έγινε προβολή ζωντανής ανάδρασης",
    "clean_signal_under_70": "καθαρό σήμα κάτω από 70%",
    "missing_one_condition": "λείπουν καθαρά δεκάδευτερα από τη μία συνθήκη",
    "unpaired_stretch": "κανένα ζεύγος δεν έχει καθαρά δεκάδευτερα και στις δύο συνθήκες",
    "no_clean_windows": "κανένα καθαρό δεκάδευτερο σε καμία συνθήκη",
    "missed_cue_or_timing_gap": "χάθηκε υπενθύμιση ή υπήρξε κενό στον χρονισμό",
}
RESEARCH_CONDITION_NAMES = {"effort": "αίσθηση", "usual": "όπως συνήθως"}


def research_text(report):
    """The research results in a few plain Greek lines, for the terminal."""
    def pct(value):
        return "—" if value is None else f"{round(100 * value)}%"

    def num(value):
        return "—" if value is None else f"{value:.3f}".replace(".", ",")

    lines = []
    for kind in ("A", "B"):
        part = report.get("kinds", {}).get(kind)
        if not part:
            continue
        check = part["first_check"]
        completed = part.get("sessions_completed", part["sessions_counted"])
        head = (f"Έρευνα {RESEARCH_KIND_NAMES[kind]}: ολοκληρώθηκαν {completed}, "
                f"μετρούν {part['sessions_counted']} από {part['sessions_needed']} συνεδρίες")
        skipped_lines = [
            f"  Δεν μετρά η {skipped['id']}: {RESEARCH_FAULT_NAMES.get(skipped['reason'], skipped['reason'])}"
            + (f" (λείπει: {RESEARCH_CONDITION_NAMES.get(skipped['condition'], skipped['condition'])})" if skipped.get("condition") else "")
            + "."
            for skipped in part["sessions_not_counted"]
        ]
        if check["status"] == "collecting":
            if part["sessions_counted"] or skipped_lines:
                lines.append(head + ". Αποτέλεσμα βγαίνει από τις 3 (ενδεικτικό) και κρίνεται στις 4.")
                lines.extend(skipped_lines)
            continue
        verdict = {
            "provisional": "ενδεικτικά, γιατί ο έλεγχος κρίνεται στις 4",
            "passed": "ο πρώτος έλεγχος ΠΕΡΑΣΕ",
            "not_passed": "ο πρώτος έλεγχος ΔΕΝ πέρασε",
        }[check["status"]]
        lines.append(head + f", {verdict}.")
        lines.append(f"  Ο έλεγχος έγινε σε {check['sessions']} συνεδρίες, με {check.get('folds', '—')} γύρους "
                     f"όπου μία συνεδρία έμενε κρυφή από το μοντέλο.")
        lines.extend(skipped_lines)
        lines.append(
            f"  Σε συνεδρία που δεν είχε δει: σωστά {pct(check['balanced_acc'])} (όριο 65%), "
            f"αίσθηση {pct(check['recall_effort'])} και συνήθως {pct(check['recall_usual'])} (όριο 55%), "
            f"κάλυψη {pct(check['coverage'])} (όριο 50%)."
        )
        lines.append(
            f"  Διαστήματα σωστά {check['stretches_right']} από {check['stretches']}. "
            f"Έλεγχος τυχαιότητας p = {num(check['randomisation_p'])} (όριο 0,05)."
        )
        top = [f"{row['signal']} ({'+' if row['effect'] > 0 else ''}{str(row['effect']).replace('.', ',')})" for row in check["signals"][:4]]
        if top:
            lines.append("  Σήματα με τη μεγαλύτερη διαφορά: " + ", ".join(top) + ".")
        foot = part["footprint_around_presses"]
        if "rise" in foot:
            lines.append(
                f"  Γύρω από {foot['pairs']} πατήματα: το μοντέλο δίνει {num(foot['mean_before_press'])} πριν "
                f"και {num(foot['mean_after_press'])} μετά (p = {num(foot.get('p_value'))})."
            )
        lost = part["lost_against_held"]
        if lost["status"] == "collecting":
            lines.append(f"  Απώλειες: {lost['pairs']} ζεύγη πριν/μετά από {lost['sessions_with_pairs']} συνεδρίες (χρειάζονται {lost['pairs_needed']} από {lost['sessions_needed']}).")
        else:
            lines.append(
                f"  Απώλειες, πριν απέναντι σε μετά το πάτημα: σωστά {pct(lost['balanced_acc'])}, "
                f"p = {num(lost['randomisation_p'])}, {'πέρασε' if lost['status'] == 'passed' else 'δεν πέρασε'}."
            )
    for key, label in (("A->B", "του Α δοκιμασμένο στο Β"), ("B->A", "του Β δοκιμασμένο στο Α")):
        moved = report.get("transfer", {}).get(key, {})
        if moved.get("status") == "measured":
            lines.append(f"Μεταφορά, μοντέλο {label}: σωστά {pct(moved['balanced_acc_all_windows'])}.")
    if not lines:
        lines.append("Έρευνα: δεν υπάρχει ακόμη καμία συνεδρία έρευνας.")
    return lines


def main():
    ap = argparse.ArgumentParser(description="The Research verdict over every Research session in the folders.")
    ap.add_argument("folders", nargs="*", help="default: recordings/old-app and recordings/v2, where they are there")
    ap.add_argument("--out", default=str(ROOT / "data"), help="where research.json goes (default data)")
    ap.add_argument("--relabellings", type=int, default=RESEARCH_PERMUTATIONS, help="rounds of the test against chance (default 1000)")
    args = ap.parse_args()
    missing = [f for f in args.folders if not Path(f).is_dir()]
    if missing:                                         # nothing is written, so a report that is there stays
        ap.error("no such folder: " + ", ".join(missing))
    folders = args.folders or [ROOT / "recordings" / "old-app", ROOT / "recordings" / "v2"]
    report = analyze_research([session(t) for t in tables(folders)], n_perm=args.relabellings)
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    (out / "research.json").write_text(json.dumps(report, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    sys.stdout.buffer.write(("\n".join(research_text(report)) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main()
