"""Points the example app at scripts/sample-server.py."""
import json
import pathlib
import re

root = pathlib.Path(__file__).resolve().parent.parent
key = json.loads((root / "sdk/samples/signed.json").read_text())["publicKey"]
file = root / "app/src/commonMain/kotlin/com/panelark/demo/PanelarkConfig.kt"
text = re.sub(r'PROJECT_ID = ".*"', 'PROJECT_ID = "plant-shop"', file.read_text())
file.write_text(re.sub(r'PUBLIC_KEY = ".*"', f'PUBLIC_KEY = "{key}"', text))
