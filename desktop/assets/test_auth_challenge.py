import unittest
import server
class AuthChallenge(unittest.TestCase):
    def test_challenges_are_not_transient(self):
        for msg in ['Sign in to confirm you are not a bot','HTTP 403 sign-in required','CAPTCHA challenge','HTTP 429 sign in to confirm']:
            code, text = server.diagnose(msg)
            self.assertEqual(code, 'authentication')
            self.assertIn('verification', text)
    def test_transient_remains_retryable(self):
        self.assertEqual(server.diagnose('HTTP error 503')[0], 'transient')
        self.assertEqual(server.diagnose('HTTP 429')[0], 'rate_limited')
