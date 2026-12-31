import math,queue,struct,sys,threading,time,unittest
from halo_live import encode_frame,Session,PACKET

class TestHaloLive(unittest.TestCase):
    def test_wire(self):
        vals=[.265,.48]*192+[20,50,200,.6,.2,.1]
        packet=encode_frame(17,vals)
        self.assertEqual(len(packet),1564)
        a=struct.unpack('<I390f',packet)
        self.assertEqual(a[0],17)
        self.assertAlmostEqual(a[1],.265)
        self.assertEqual(a[385:388],(20,50,200))
    def test_validation(self):
        for seq,vals in [(0,[0]*390),(1,[0]*389),(1,[math.nan]*390),(1,[math.inf]*390),(1,[3]*390),(1,['0']*390),(True,[0]*390)]:
            with self.assertRaises(ValueError):encode_frame(seq,vals)
    def test_bounded_latest_slot(self):
        class Process:
            pid=123
            def poll(self):return None
        s=Session.__new__(Session);s.p=Process();s.done=threading.Event();s.queue=queue.Queue(maxsize=1)
        s.seq=s.ack=s.dropped=s.sent=0
        for n in range(1,101):s.push(n,[0]*390)
        self.assertEqual(s.queue.qsize(),1)
        self.assertEqual(s.dropped,99)
        self.assertEqual(struct.unpack_from('<I',s.queue.get())[0],100)
    def test_real_pipe_and_shutdown(self):
        child="import sys,struct;\nwhile True:\n b=sys.stdin.buffer.read(1564)\n if len(b)!=1564:break\n print('FRAME',struct.unpack_from('<I',b)[0],flush=True)"
        session=Session('test',[sys.executable,'-u','-c',child])
        try:
            for n in range(1,101):session.push(n,[0]*390)
            end=time.monotonic()+4
            while session.ack<100 and time.monotonic()<end:time.sleep(.02)
            self.assertEqual(session.ack,100)
            self.assertLessEqual(session.queue.qsize(),1)
            self.assertGreaterEqual(session.dropped,0)
        finally:session.stop()
        self.assertIsNotNone(session.p.poll())
if __name__=='__main__':unittest.main()
