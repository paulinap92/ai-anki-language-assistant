"""Mobile exercise modes built on the existing normalized PracticeService items."""
import json
import random
import unicodedata
from dataclasses import asdict
from src.practice.service import PracticeService
from .local_library import list_cards

MODES = {"choice", "typing", "translation", "grammar", "listening", "mixed"}


def _normalize(value):
    return " ".join(unicodedata.normalize("NFC", value).strip().casefold().split())


def check_answer(answer, expected):
    # Preserve diacritics and punctuation: a missing accent can be a real error.
    return _normalize(answer) == _normalize(expected)


def build(directory, language, mode, seed=None, limit=20, external_notes_json=""):
    from .anki_runtime import normalize_notes
    if mode not in MODES or not 1 <= int(limit) <= 50:
        raise ValueError("Invalid practice configuration")
    notes = normalize_notes(external_notes_json, language) if external_notes_json else [n for n in json.loads(list_cards(directory))
             if n.get("card", {}).get("target_language", "").casefold() == language.casefold()]
    items = PracticeService.from_anki_cards(notes)
    by_id = {n["note"]: n["card"] for n in notes}
    rng = random.Random(seed)
    base = PracticeService.build_questions(items, rng=rng)
    result = []
    for question in base:
        item = question.item
        card = by_id[item.note_id]
        selected = mode
        if mode == "mixed":
            selected = rng.choice(["choice", "typing", "translation", "listening"]
                                  if item.item_type == "vocabulary" else ["grammar", "listening"])
        q = asdict(question)
        q["mode"] = selected
        q["audio_text"] = ""
        q["review_target"] = item.answer
        q["review_kind"] = item.item_type
        if selected == "grammar":
            if item.item_type != "grammar":
                continue
        elif selected == "translation":
            if item.item_type != "vocabulary" or not card.get("translation", "").strip():
                if mode != "mixed":
                    continue
                q["mode"] = "typing"
                q["options"] = []
            else:
                q["prompt"] = "Translate into " + language + ":\n\n" + card["translation"]
                q["options"] = []
        elif selected == "listening":
            if not item.example.strip():
                continue
            q["prompt"] = "Listen and type the complete sentence."
            q["audio_text"] = item.example
            q["correct_answer"] = item.example
            q["options"] = []
        elif selected == "typing":
            q["options"] = []
        # With one card there are no distractors. Require recall instead.
        if len(q["options"]) < 2:
            q["options"] = []
        result.append(q)
        if len(result) >= int(limit):
            break
    return json.dumps(result, ensure_ascii=False)
