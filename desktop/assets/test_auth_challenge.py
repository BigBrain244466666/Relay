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
    def test_retry_count_and_stream_close(self):
        from unittest.mock import patch, Mock
        with patch.object(server.time,'sleep') as wait:
            operation = Mock(side_effect=[RuntimeError('HTTP error 503')]*3+['ok'])
            self.assertEqual(server.retry_media(operation),'ok')
            self.assertEqual([call.args[0] for call in wait.call_args_list],[.4,.8,1.6])
            for msg in ['HTTP 403','HTTP 429','CAPTCHA','disk full','HTTP 502']:
                op=Mock(side_effect=RuntimeError(msg))
                with self.assertRaises(RuntimeError):server.retry_media(op)
                self.assertEqual(op.call_count,4 if msg=='HTTP 502' else 1)
            closed=[]
            def stream():
                try:
                    if len(closed)<2:raise RuntimeError('timed out')
                    yield b'first'
                finally:closed.append(1)
            iterator,first=server.start_stream(stream)
            self.assertEqual(len(closed),2)
            self.assertEqual(first,b'first')
            iterator.close()
