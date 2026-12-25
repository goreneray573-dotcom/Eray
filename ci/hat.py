"""WebRTC ile gerçekten bağlanan karşı taraf."""
import asyncio, threading, time
from aiortc import RTCPeerConnection, RTCSessionDescription
from aiortc.mediastreams import AudioStreamTrack

class Hat:
    def __init__(self):
        self.loop = asyncio.new_event_loop(); threading.Thread(target=self.loop.run_forever, daemon=True).start(); self.n = 0; self.st = ''
    def run(self, c): return asyncio.run_coroutine_threadsafe(c, self.loop).result(40)
    async def _pc(self):
        self.pc = RTCPeerConnection(); self.pc.addTrack(AudioStreamTrack())
        @self.pc.on('track')
        def tr(t): asyncio.ensure_future(self._read(t))
        @self.pc.on('connectionstatechange')
        def cs(): self.st = self.pc.connectionState; print('   hat:', self.st, flush=True)
    async def _read(self, t):
        try:
            while True: await t.recv(); self.n += 1
        except Exception: pass
    async def _offer(self):
        await self._pc(); await self.pc.setLocalDescription(await self.pc.createOffer()); return self.pc.localDescription.sdp
    async def _ans(self, s): await self.pc.setRemoteDescription(RTCSessionDescription(s, 'answer'))
    async def _reply(self, s):
        await self._pc(); await self.pc.setRemoteDescription(RTCSessionDescription(s, 'offer')); await self.pc.setLocalDescription(await self.pc.createAnswer()); return self.pc.localDescription.sdp
    def offer(self): return self.run(self._offer())
    def answer(self, s): self.run(self._ans(s))
    def reply(self, s): return self.run(self._reply(s))
    def close(self): self.run(self.pc.close())
