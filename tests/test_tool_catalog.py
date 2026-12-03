import unittest
from agent_core.tool_catalog import catalog, LABELS
from agent_core.tools import ALL_TOOLS


class ToolCatalogTests(unittest.TestCase):
    def test_contact_sending_is_not_available(self):
        from agent_core import tools
        self.assertFalse(hasattr(tools, "send_whatsapp_to_contact"))
        self.assertNotIn("send_whatsapp_to_contact", {fn.__name__ for fn in ALL_TOOLS})

    def test_catalog_matches_real_tools_without_duplicates(self):
        rows = catalog(ALL_TOOLS)
        self.assertEqual({row["id"] for row in rows}, {fn.__name__ for fn in ALL_TOOLS})
        self.assertEqual(len(rows), len({row["id"] for row in rows}))
        self.assertTrue(all(row["title"] and row["prompt"] for row in rows))

    def test_unregistered_callable_is_not_advertised(self):
        def unexpected_tool():
            pass
        self.assertEqual(catalog([unexpected_tool]), [])
