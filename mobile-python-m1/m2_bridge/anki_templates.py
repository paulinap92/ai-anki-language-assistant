"""Expose the exact original desktop note templates, not mobile replicas."""
import json
from src.anki import templates as t


def missing_templates(existing_json):
    existing = {m["name"] for m in json.loads(existing_json)}
    models = [
        {"name": t.MODEL_NAME, "fields": t.MODEL_FIELDS, "front": t.FRONT_TEMPLATE,
         "back": t.BACK_TEMPLATE, "css": t.CARD_CSS, "card_name": "Card 1"},
        {"name": t.GRAMMAR_MODEL_NAME, "fields": t.GRAMMAR_MODEL_FIELDS,
         "front": t.GRAMMAR_FRONT_TEMPLATE, "back": t.GRAMMAR_BACK_TEMPLATE,
         "css": t.GRAMMAR_CARD_CSS, "card_name": "Card 1"},
    ]
    return json.dumps([m for m in models if m["name"] not in existing], ensure_ascii=False)
