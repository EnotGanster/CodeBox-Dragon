import json
import threading
import unittest
from http.client import HTTPConnection
from unittest.mock import patch
import server


class Bridge(unittest.TestCase):
    def setUp(self):
        server.TIMES.clear()
        self.token="X"*40
        self.sample={"question":"Исправь","files":{"A.java":"class A { int x = 0; }"},"history":[],"log":"line 1"}
        self.answer={"answer":"Готово","edits":[{"path":"A.java","before":"x = 0","after":"x = 1"}]}
        self.app=server.create("127.0.0.1",0,self.token,ask=lambda _:self.answer,limit=2)
        self.thread=threading.Thread(target=self.app.serve_forever,args=(0.05,),daemon=True)
        self.thread.start()

    def tearDown(self):
        self.app.shutdown()
        self.app.server_close()
        self.thread.join()

    def post(self,data,token=None):
        c=HTTPConnection(*self.app.server_address,timeout=3)
        try:
            c.request("POST","/dragon/chat",json.dumps(data).encode(),{"Authorization":"Bearer "+(token or self.token),"Content-Type":"application/json"})
            r=c.getresponse()
            return r.status,json.loads(r.read())
        finally:
            c.close()

    def test_contract(self):
        self.assertEqual(self.post(self.sample),(200,self.answer))
        self.assertEqual(self.post(self.sample,"wrong")[0],401)
        self.assertEqual(self.post(dict(self.sample,files={"../key.java":"secret"}))[0],400)
        self.assertEqual(self.post(dict(self.sample,question="x"*190000))[0],413)

    def test_scope(self):
        self.answer["edits"][0]["path"]="Other.java"
        self.assertEqual(self.post(self.sample)[0],502)
        self.answer["edits"][0]["path"]="A.java"
        self.answer["edits"][0]["before"]=" "
        self.assertEqual(self.post(self.sample)[0],502)
        self.assertEqual(self.post(self.sample)[0],429)

    def test_provider(self):
        with patch.dict("os.environ",{"OPENAI_API_KEY":"test-only"}),patch("server.http.client.HTTPSConnection") as conn:
            client=conn.return_value
            response=client.getresponse.return_value
            response.status=200
            response.read.return_value=json.dumps({"status":"completed","output":[{"type":"message","content":[{"type":"output_text","text":json.dumps(self.answer)}]}]}).encode()
            self.assertEqual(server.provider(self.sample),self.answer)
            args=client.request.call_args.args
            self.assertEqual(args[:2],("POST","/v1/responses"))
            payload=json.loads(args[2])
            self.assertFalse(payload["store"])
            self.assertTrue(payload["text"]["format"]["strict"])
            self.assertNotIn("test-only",args[2].decode())
            response.status=401
            with self.assertRaises(RuntimeError):
                server.provider(self.sample)


if __name__=="__main__":
    unittest.main()
