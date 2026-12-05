#!/usr/bin/env python3
"""Validate the five Android locales without needing an Android SDK."""
from collections import Counter
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MODULES = {"app": "com.samyak.iptvminepro", "television": "com.samyak.television", "Player": "com.samyak.player"}
LOCALES = ("values", "values-de", "values-ru", "values-lo", "values-zh-rCN")
FORMAT = re.compile(r"%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z%])")


def placeholders(text):
    return Counter((m[1], m[2]) for m in FORMAT.finditer(text) if m[2] not in ("%", "n"))


def read_resources(module, locale):
    path = ROOT / module / "src/main/res" / locale / "strings.xml"
    entries = {}
    for element in ET.parse(path).getroot():
        if element.tag not in ("string", "plurals"):
            continue
        name = element.attrib["name"]
        assert name not in entries, f"{path}: duplicate key {name}"
        entries[name] = element
    return entries


def main():
    definitions = {}
    for module in MODULES:
        base = read_resources(module, "values")
        definitions[module] = base
        required = {key for key, entry in base.items() if entry.get("translatable") != "false"}
        for locale in LOCALES:
            entries = read_resources(module, locale)
            assert required <= entries.keys(), f"{module}/{locale}: missing {required - entries.keys()}"
            assert entries.keys() <= base.keys(), f"{module}/{locale}: extra {entries.keys() - base.keys()}"
            for key in required:
                reference, translated = base[key], entries[key]
                assert reference.tag == translated.tag, f"{module}/{locale}/{key}: resource type differs"
                original_items = list(reference) if reference.tag == "plurals" else [reference]
                items = list(translated) if translated.tag == "plurals" else [translated]
                expected = placeholders("".join(original_items[-1].itertext()))
                if reference.tag == "plurals":
                    quantities = [item.attrib["quantity"] for item in items]
                    assert "other" in quantities, f"{module}/{locale}/{key}: missing other"
                    assert len(quantities) == len(set(quantities)), f"{module}/{locale}/{key}: duplicate quantity"
                for item in items:
                    text = "".join(item.itertext())
                    actual = placeholders(text)
                    assert actual == expected, f"{module}/{locale}/{key}: {actual} != {expected}"
                    assert all(index is not None for index, _ in actual), f"{module}/{locale}/{key}: unnumbered format argument"
        for xml in (ROOT / module / "src/main").rglob("*.xml"):
            ET.parse(xml)
        print(f"{module}: {len(required)} translatable keys, five locales and placeholders aligned")

    for module, namespace in MODULES.items():
        for path in (ROOT / module / "src/main").rglob("*.kt"):
            source = path.read_text()
            imported = re.search(r"^import (com\.samyak\.[\w.]+)\.R$", source, re.M)
            owner = next((m for m, ns in MODULES.items() if imported and imported[1] == ns), module)
            for kind, key in re.findall(r"(?<![\w.])R\.(string|plurals)\.(\w+)", source):
                assert key in definitions[owner], f"{path.relative_to(ROOT)}: unresolved {owner}:R.{kind}.{key}"
                assert definitions[owner][key].tag == kind, f"{path}: wrong type for {key}"
    print("Kotlin string/plural references resolved")


if __name__ == "__main__":
    main()
