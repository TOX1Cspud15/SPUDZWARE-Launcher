from pathlib import Path
r=Path(__file__).resolve().parents[2]
s=(r/'tests/desktop-boot114.mjs').read_text(encoding='utf-8').replace('Reports/desktop-modpacks114','Reports/desktop-boot115').replace('desktop-boot114-fixture','desktop-boot115-fixture')
s=s.replace("['/style',await readFile('src/quality.css')]","['/style',Buffer.concat([await readFile('src/styles.css'),await readFile('src/quality.css')])]")
s=s.replace("await page.screenshot({path:report+'/BOOT-ANIMATION.png'});",'''for(const [width,height,expected,margin] of [[1280,820,290,32],[960,640,205,16]]){
 await page.setViewportSize({width,height});
 const dimensions=await page.evaluate(()=>{const animated=document.querySelector('.startup-visual'),old=document.querySelector('.baseline-logo');const style=getComputedStyle(animated),videoStyle=getComputedStyle(animated.querySelector('video'));return {width:animated.getBoundingClientRect().width,height:animated.getBoundingClientRect().height,oldWidth:old.getBoundingClientRect().width,oldHeight:old.getBoundingClientRect().height,margin:parseFloat(style.marginBottom),oldMargin:parseFloat(getComputedStyle(old).marginBottom),background:style.backgroundColor,shadow:style.boxShadow,blend:videoStyle.mixBlendMode};});
 assert.equal(dimensions.width,expected);assert.equal(dimensions.height,expected);assert.equal(dimensions.oldWidth,expected);assert.equal(dimensions.oldHeight,expected);assert.equal(dimensions.margin,margin);assert.equal(dimensions.oldMargin,margin);assert.equal(dimensions.background,'rgba(0, 0, 0, 0)');assert.equal(dimensions.shadow,'none');assert.equal(dimensions.blend,'screen');
 await page.screenshot({path:report+'/BOOT-'+width+'.png'});
}checks.push('Animated logo uses the exact original 290px/205px square size and 32px/16px spacing, with a transparent surround and no video panel/shadow.');''')
s=s.replace("await page.getByRole('img',{name:'SPUDZWARE',exact:true}).waitFor();checks.push('An actual missing", "await page.getByRole('img',{name:'SPUDZWARE',exact:true}).waitFor();assert.equal(await page.locator('video').count(),0);checks.push('An actual missing")
(r/'tests/desktop-boot115.mjs').write_text(s,encoding='utf-8')
