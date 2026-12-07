"""Focused checks for launcher profile path selection and Java argfile quoting."""

import sys
import unittest
from pathlib import Path

TOOLS = Path(__file__).resolve().parents[1]
if str(TOOLS) not in sys.path:
    sys.path.insert(0, str(TOOLS))

from launch_production_client import (  # noqa: E402
    ASSETS,
    DEFAULT_GAME_DIR,
    PROFILE,
    ROOT,
    profile_paths,
    quote_argfile_value,
    resolve_game_dir,
)

CUSTOM_GAME_DIR = ROOT / ".local-cache/gcyr-client/gcyr-test"


class GameDirSelectionTests(unittest.TestCase):
    def test_default_game_dir_preserves_legacy_profile(self):
        self.assertEqual(resolve_game_dir(DEFAULT_GAME_DIR), ROOT / ".local-cache/production/client")

    def test_relative_game_dir_resolves_against_root(self):
        self.assertEqual(resolve_game_dir(Path(".local-cache/gcyr-client/gcyr-test")), CUSTOM_GAME_DIR)

    def test_absolute_game_dir_is_unchanged(self):
        self.assertEqual(resolve_game_dir(CUSTOM_GAME_DIR), CUSTOM_GAME_DIR)

    def test_default_profile_paths_match_legacy_layout(self):
        paths = profile_paths(DEFAULT_GAME_DIR)
        self.assertEqual(paths.game, DEFAULT_GAME_DIR)
        self.assertEqual(paths.libraries, DEFAULT_GAME_DIR / "libraries")
        self.assertEqual(paths.natives, DEFAULT_GAME_DIR / "natives")
        self.assertEqual(paths.profile, DEFAULT_GAME_DIR / f"versions/{PROFILE}/{PROFILE}.json")
        self.assertEqual(paths.client, DEFAULT_GAME_DIR / "versions/1.20.1/1.20.1.jar")
        self.assertEqual(paths.argument_file, DEFAULT_GAME_DIR / "production-client.args")
        self.assertEqual(paths.record, DEFAULT_GAME_DIR / "production-launch.json")
        self.assertEqual(paths.log, DEFAULT_GAME_DIR / "production-client-console.log")

    def test_custom_profile_paths_stay_inside_selected_game_dir(self):
        paths = profile_paths(CUSTOM_GAME_DIR)
        owned = ("game", "libraries", "natives", "mods", "versions", "profile", "client",
                 "quick_play", "argument_file", "bootstrap", "config", "shaderpack", "record", "log")
        for name in owned:
            path = getattr(paths, name)
            self.assertTrue(path.is_relative_to(CUSTOM_GAME_DIR), f"{name}: {path}")
        self.assertEqual(paths.quick_play, CUSTOM_GAME_DIR / "quickPlay.json")
        self.assertEqual(paths.bootstrap,
                         CUSTOM_GAME_DIR / "RosettaRemoteDebugBridge/client/RocketValidationBridge.java")
        self.assertEqual(paths.config, CUSTOM_GAME_DIR / "config/oculus.properties")
        self.assertEqual(paths.shaderpack, CUSTOM_GAME_DIR / "shaderpacks/RocketFlow_ROCKET")
        self.assertEqual(ASSETS, ROOT / ".local-cache/minecraft-assets")
        self.assertFalse(ASSETS.is_relative_to(CUSTOM_GAME_DIR))

    def test_profile_paths_accept_relative_game_dir(self):
        paths = profile_paths(Path(".local-cache/gcyr-client/gcyr-test"))
        self.assertEqual(paths.game, CUSTOM_GAME_DIR)
        self.assertEqual(paths.argument_file, CUSTOM_GAME_DIR / "production-client.args")


class JavaArgfileQuotingTests(unittest.TestCase):
    def test_plain_value_is_quoted(self):
        self.assertEqual(quote_argfile_value("-Xmx4G"), '"-Xmx4G"')

    def test_windows_path_with_spaces_escapes_backslashes(self):
        value = r"C:\Program Files\Eclipse Adoptium\jdk-17.0.18.8-hotspot\bin\java.exe"
        self.assertEqual(quote_argfile_value(value),
                         r'"C:\\Program Files\\Eclipse Adoptium\\jdk-17.0.18.8-hotspot\\bin\\java.exe"')

    def test_literal_quotes_are_escaped(self):
        value = '-Drocket.message=say "hello world"'
        self.assertEqual(quote_argfile_value(value), '"-Drocket.message=say \\"hello world\\""')

    def test_backslashes_are_doubled_even_at_end(self):
        self.assertEqual(quote_argfile_value(r"C:\Games\Rocket\\"), r'"C:\\Games\\Rocket\\\\"')


if __name__ == "__main__":
    unittest.main()
