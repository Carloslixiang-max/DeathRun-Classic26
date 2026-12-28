"""Local-only browser layout, data binding and interaction checks for the harbour route reader."""
from playwright.sync_api import sync_playwright
from pathlib import Path
import json,shutil,sys

def verify(condition,message):
    if not condition:raise AssertionError(message)

def main():
    source,target=map(lambda x:Path(x).resolve(),sys.argv[1:3])
    target.mkdir(parents=True,exist_ok=True)
    compact="--quick" in sys.argv
    cases=[(1460,975),(390,844)] if compact else [(760,840),(320,670),(390,844),(430,900),(360,800),(768,1024),(1024,760),(1440,900)]
    result=[]
    with sync_playwright() as pw:
        b=pw.chromium.launch(executable_path=shutil.which("chromium"),headless=True)
        for w,h in cases:
            ctx=b.new_context(viewport={"width":w,"height":h},device_scale_factor=1,offline=True,
                reduced_motion="reduce",locale="zh-CN",has_touch=w<761)
            page=ctx.new_page()
            errors=[]
            page.on("pageerror",lambda e:errors.append(str(e)))
            page.on("request",lambda r:errors.append("external") if r.url.startswith(("http:","https:")) else None)
            page.set_content(source.read_text(encoding="utf-8"),wait_until="load")
            page.set_default_timeout(5000)
            verify(not errors,errors)
            verify(page.locator("#stops button").count()==6,"six gates")
            page.evaluate("() => Promise.all(Array.from(document.images).filter(x=>x.hasAttribute('src')).map(x=>{x.loading='eager';return x.decode()}))")
            verify(page.evaluate("document.body.scrollWidth<=innerWidth+1"),"horizontal overflow "+str(w))
            show=compact or w in (1440,390)
            if show:page.screenshot(path=target/f"cover-{w}.png")
            for role in ["death","watch","runner"]:
                page.locator(f"button[data-role={role}]").click()
                verify(page.locator(f"button[data-role={role}]").get_attribute("aria-pressed")=="true",role)
                verify(page.locator("#roleSteps li").count()==3,"instructions")
            for i in range(6):
                page.locator("#stops button").nth(i).click()
                verify(page.locator("#gateName").inner_text()==page.evaluate(f"layout.stages[{i}].gate"),i)
                for lane in ("gold","wide"):
                    page.locator("#"+lane).click()
                    verify(page.evaluate("Number(range.max)===travel().points.length-1"),"samples")
                    verify(page.locator("#devices button").count()==2,"devices")
                    for j in range(2):
                        page.locator("#devices button").nth(j).click()
                        verify(page.evaluate("0<frame && frame<last() && !playing"),[w,i,lane,j])
                        verify(page.evaluate("()=>{const d=current().devices[chosen],p=travel().points[frame];return p[1]<d.z1&&p[1]>=d.z1-1.31;}"),"jump target")
                verify(page.evaluate("document.body.scrollWidth<=innerWidth+1"),"screen "+str(w))
                if compact:break
            if show:
                page.locator("#through").evaluate("p=>p.scrollIntoView()")
                page.screenshot(path=target/f"room-{w}.png")
                page.locator(".flight").evaluate("p=>p.scrollIntoView({block:'center'})")
                page.screenshot(path=target/f"plan-{w}.png")
            page.locator("#rewind").click()
            page.locator("#play").click()
            page.wait_for_selector('button#play[aria-pressed="true"]')
            for _ in range(50):
                if page.evaluate("frame>2"):break
                page.wait_for_timeout(50)
            verify(page.evaluate("frame>2"),"playback advances")
            page.locator("#play").click()
            verify(page.evaluate("!playing"),"pause")
            page.locator("#scrub").press("End")
            verify(page.evaluate("frame===last()"),"seek")
            for rate in (.5,2,1):
                page.locator("#speed").click()
                verify(page.evaluate("rate")==rate,"rate")
            page.locator("#gateShot").click()
            page.wait_for_selector("dialog[open]")
            first=page.locator("#pictureTitle").inner_text()
            page.keyboard.press("ArrowRight")
            verify(first!=page.locator("#pictureTitle").inner_text(),"photo advance")
            page.keyboard.press("ArrowLeft")
            verify(first==page.locator("#pictureTitle").inner_text(),"photo back")
            verify(page.evaluate("shots.length===Object.keys(pictures).length && shots.length===31"),"all photos")
            verify(page.evaluate("zoom.scrollWidth<=zoom.clientWidth+1"),"dialog fits")
            if w<761:
                cdp=ctx.new_cdp_session(page)
                area=page.locator("#zoomImg").bounding_box()
                def swipe(x0,x1):
                    for kind,at in [("touchStart",x0),("touchMove",(x0+x1)/2),("touchMove",x1),("touchEnd",None)]:
                        contacts=[] if at is None else [dict(x=area['x']+at*area['width'],y=area['y']+area['height']*.5)]
                        cdp.send("Input.dispatchTouchEvent",dict(type=kind,touchPoints=contacts))
                    page.wait_for_timeout(80)
                swipe(.7,.64)
                verify(page.locator("#pictureTitle").inner_text()==first,"accidental touch")
                swipe(.79,.23)
                verify(page.locator("#pictureTitle").inner_text()!=first,"swipe next")
                swipe(.25,.74)
                verify(page.locator("#pictureTitle").inner_text()==first,"swipe back")
                cdp.detach()
            if show:page.screenshot(path=target/f"photo-{w}.png")
            page.keyboard.press("Escape")
            verify(not page.locator("dialog").is_visible(),"dialog")
            page.locator("#roleShot").click()
            page.wait_for_selector("dialog[open]")
            page.mouse.click(1,h-1)
            verify(not page.locator("dialog").is_visible(),"backdrop")
            for area in ["alpine","garden"]:
                verify(page.locator("#"+area+" button").count()==7,"two extra courses")
                page.locator("#"+area+" button").nth(4).click()
                verify(page.locator("dialog").is_visible(),area)
                verify(("霜钟" if area=="alpine" else "星盘") in page.locator("#pictureTitle").inner_text(),area)
                page.keyboard.press("Escape")
                verify(page.evaluate("document.body.scrollWidth<=innerWidth+1"),"course overflow")
            verify(not errors,errors)
            result.append({"width":w,"height":h,"allChapters":not compact,"offline":True,"opened":"offline-set-content","photos":31,"touchSwipe":w<761,"errors":errors})
            print("ok",w,h,flush=True)
            ctx.close()
        b.close()
    (target/"checks.json").write_text(json.dumps(result,indent=2)+"\n")
if __name__=="__main__":main()
