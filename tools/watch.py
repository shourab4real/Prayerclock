"""The owner's phone looks at the live link, with the pretend mailbox: watch.py LINK OUT [blocked] SECONDS"""
import sys,time
from playwright.sync_api import sync_playwright as P
link,out=sys.argv[1:3];sec=float(sys.argv[-1]);bl='blocked' in sys.argv
link='http://127.0.0.1:8088/?near&b=ws://127.0.0.1:8088/peerjs#'+link.split('#')[1]
A=['--force-webrtc-ip-handling-policy=disable_non_proxied_udp'] if bl else ['--disable-features=WebRtcHideLocalIpsWithMdns']
with P() as p:
    b=p.chromium.launch(executable_path='/usr/bin/google-chrome',args=A);c=b.new_context(viewport={'width':390,'height':760},device_scale_factor=2,is_mobile=True,has_touch=True);v=c.new_page()
    v.on('console',lambda m:m.type=='error' and print('  console',m.text[:200]));t0=time.time();v.goto(link);last=None
    while time.time()-t0<sec:
        s=v.evaluate("[document.body.className,document.getElementById('w').textContent,v.videoWidth+'x'+v.videoHeight,v.style.filter]")
        if s!=last:print('  %.1f'%(time.time()-t0),s,flush=True);last=s
        v.wait_for_timeout(200)
    print('  frames',v.evaluate("v.getVideoPlaybackQuality().totalVideoFrames"),'played',v.evaluate("v.currentTime"),flush=True)
    v.screenshot(path=out+'.png');v.goto('about:blank');v.wait_for_timeout(300);b.close()
