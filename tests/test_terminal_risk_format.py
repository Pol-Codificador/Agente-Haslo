import unittest
from agent_core.security import classify_terminal_command_risk


class TerminalRiskFormatTests(unittest.TestCase):
    def test_format_table_is_not_disk_formatting(self):
        command = "Get-Process | Where-Object { $_.MainWindowTitle -ne '' } | Select-Object ProcessName, MainWindowTitle | Format-Table -AutoSize"
        self.assertIsNone(classify_terminal_command_risk(command))

    def test_real_disk_formatting_still_requires_confirmation(self):
        self.assertEqual(classify_terminal_command_risk("format D: /FS:NTFS"), "Formateo / partición de disco")
        self.assertEqual(classify_terminal_command_risk("diskpart /s commands.txt"), "Formateo / partición de disco")
