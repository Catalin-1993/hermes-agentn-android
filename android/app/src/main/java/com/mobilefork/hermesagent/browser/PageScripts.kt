package com.mobilefork.hermesagent.browser

/*
 * What runs inside a page. The recorder that writes down what the person shows and the agent that does it
 * again share the first part, so a button has the same name and the same address in the page for both.
 */

/** Naming, finding and reading what can be pressed or filled in, also inside web components and same-site frames. */
private const val PAGE_JS = """
var PRESS='a[href],button,input:not([type=hidden]),select,textarea,summary,[role=button],[role=link],[role=tab],[role=menuitem],[role=menuitemcheckbox],[role=menuitemradio],[role=checkbox],[role=radio],[role=switch],[role=option],[role=combobox],[role=textbox],[contenteditable=""],[contenteditable=true],[contenteditable=plaintext-only],[onclick]';
function tag(e){return (e.tagName||'').toLowerCase();}
function norm(s){return String(s||'').replace(/\s+/g,' ').trim().toLowerCase();}
function gather(root,out,every){var l=root.querySelectorAll('*');for(var i=0;i<l.length;i++){var e=l[i];if(every||e.matches(PRESS))out.push(e);
if(e.shadowRoot)gather(e.shadowRoot,out,every);
if(e.tagName==='IFRAME'||e.tagName==='FRAME'){var d=null;try{d=e.contentDocument;}catch(x){}if(d&&d.documentElement)gather(d,out,every);}}return out;}
function box(e){var r=e.getBoundingClientRect(),y=r.top,w=e.ownerDocument.defaultView;try{while(w&&w!==window&&w.frameElement){y+=w.frameElement.getBoundingClientRect().top;w=w.parent;}}catch(x){}
return {top:y,bottom:y+r.height,width:r.width,height:r.height};}
function seen(e){var r=e.getBoundingClientRect();if(r.width<2||r.height<2)return false;var s=getComputedStyle(e);return s.visibility!=='hidden'&&s.display!=='none';}
function ticks(e){var t=tag(e),y=(e.type||'').toLowerCase();return t==='input'&&(y==='checkbox'||y==='radio');}
function usable(e){return seen(e)||(ticks(e)&&!!e.labels&&!!e.labels[0]&&seen(e.labels[0]));}
function writes(e){var t=tag(e);if(t==='textarea'||e.isContentEditable)return true;return t==='input'&&!/^(checkbox|radio|submit|button|image|reset|file)$/.test((e.type||'').toLowerCase());}
function lab(e){var t=tag(e),s='';
if(t==='input'&&/^(submit|button|reset)$/.test(e.type))s=e.value||'';
if(!s)s=e.getAttribute('aria-label')||'';
if(!s){var by=e.getAttribute('aria-labelledby');if(by){var n=by.split(/\s+/).map(function(i){var x=e.getRootNode().getElementById&&e.getRootNode().getElementById(i);return x?x.textContent:'';}).join(' ');s=n.trim();}}
if(!s&&e.labels&&e.labels.length)s=e.labels[0].innerText||'';
if(!s&&(t==='input'||t==='textarea'))s=e.placeholder||e.title||e.name||'';
if(!s&&t==='select')s=e.name||'';
if(!s&&e.isContentEditable)s=e.getAttribute('data-placeholder')||e.getAttribute('title')||'';
if(!s&&!e.isContentEditable&&t!=='input'&&t!=='textarea'&&t!=='select')s=e.innerText||e.title||'';
if(!s){var i=e.querySelector&&e.querySelector('img[alt],svg[aria-label]');if(i)s=i.alt||i.getAttribute('aria-label')||'';}
return String(s).replace(/\s+/g,' ').trim().slice(0,100);}
function sec(e){var t=(e.type||'').toLowerCase();if(t==='password')return true;
var a=((e.autocomplete||'')+' '+(e.name||'')+' '+(e.id||'')).toLowerCase();
return /(^|\s)cc-|one-time-code|card.?num|cardnumber|cvv|cvc|csc|iban|passw|\bpin\b|\bcnp\b|\bssn\b|passport/.test(a);}
function kindOf(e){var t=tag(e);return e.getAttribute('role')||(t==='input'?(e.type||'text'):(e.isContentEditable&&t!=='textarea'?'textbox':t));}
function steady(s){return !!s&&s.length<=60&&!/\d{3,}|[:{}]/.test(s);}
function esc(s){return window.CSS&&CSS.escape?CSS.escape(s):s;}
function addr(e){var root=e.getRootNode(),t=tag(e);
function one(s){try{var l=root.querySelectorAll(s);return l.length===1&&l[0]===e;}catch(x){return false;}}
function att(n){var v=e.getAttribute(n);return v&&v.length<=160?'['+n+'="'+v.replace(/["\\]/g,function(m){return '\\'+m;})+'"]':'';}
if(steady(e.id)&&one('#'+esc(e.id)))return {selector:'#'+esc(e.id),sure:true};
var names=['data-testid','data-test','data-qa','name','aria-label','placeholder','href','title'];
for(var i=0;i<names.length;i++){var a=att(names[i]);if(a&&one(t+a))return {selector:t+a,sure:true};}
if(ticks(e)&&att('name')&&att('value')&&one(t+att('name')+att('value')))return {selector:t+att('name')+att('value'),sure:true};
var parts=[],n=e;while(n&&n.nodeType===1&&parts.length<12){if(n!==e&&steady(n.id)){parts.unshift('#'+esc(n.id));break;}
var k=1,s=n;while((s=s.previousElementSibling)){if(s.tagName===n.tagName)k++;}parts.unshift(tag(n)+':nth-of-type('+k+')');n=n.parentElement;}
return {selector:parts.join(' > '),sure:false};}
function facts(e){var t=tag(e),y=(e.type||'').toLowerCase(),f=e.form||(e.closest&&e.closest('form'));
var posts=!!f&&String(f.getAttribute('method')||'get').toLowerCase()==='post';
var button=(t==='button'&&(y==='submit'||y===''))||(t==='input'&&(y==='submit'||y==='image'));
var about=(y+' '+(e.getAttribute('role')||'')+' '+(e.name||'')+' '+(e.id||'')+' '+lab(e)+' '+(f?(f.getAttribute('role')||'')+' '+(f.getAttribute('action')||''):'')).toLowerCase();
var search=!posts&&!e.isContentEditable&&(e.name==='q'||(t!=='textarea'&&/search|caut|such|query/.test(about)));
var a=addr(e);return {label:lab(e),kind:kindOf(e),selector:a.selector,sure:a.sure,submits:button&&posts,search:search,secret:sec(e),link:t==='a'};}
"""

internal const val PAGE_TEXT_JS = "(function(){return document.body?String(document.body.innerText||'').slice(0,40000):''})()"

/** What [ref] of the last reading is: its name, and what pressing it would do. */
internal fun describeScript(ref: Int): String =
    "(function(){$PAGE_JS var e=(window.__hermesRefs||[])[$ref];if(!e||!e.isConnected)return '';return JSON.stringify(facts(e));})()"

/**
 * Looks for the element [wanted] (label, selector, sure, kind as JSON) describes and answers with its ref, or -1.
 * Its name counts most; an address in the page counts as much only when it does not depend on where the element stands.
 */
internal fun findScript(wanted: String): String = """
(function(){$PAGE_JS
var w=$wanted,want=norm(w.label),all=gather(document,[]),best=null,top=0;
for(var i=0;i<all.length;i++){var e=all[i],s=0,hit=false;try{hit=!!w.selector&&e.matches(w.selector);}catch(x){}
var l=norm(lab(e)),same=want&&l===want;if(!hit&&!same&&!(want.length>3&&l.length>3&&(l.indexOf(want)>=0||want.indexOf(l)>=0)))continue;
if(hit)s+=w.sure?6:(want?2:4);
if(same)s+=5;else if(want)s+=l&&(l.indexOf(want)>=0||want.indexOf(l)>=0)?2:0;
if(w.kind&&kindOf(e)===w.kind)s+=1;
if(s>=5&&s>top&&usable(e)&&!e.disabled){best=e;top=s;}}
if(!best&&!w.field&&(w.selector||want)){var every=gather(document,[],true);
for(var j=every.length-1;j>=0&&!best;j--){var x=every[j],m=false;try{m=!!w.selector&&x.matches(w.selector);}catch(q){}
if((want?norm(x.textContent)===want:m)&&seen(x))best=x;}}
if(!best)return '-1';
var refs=window.__hermesRefs=window.__hermesRefs||[],at=refs.indexOf(best);if(at<0)at=refs.push(best)-1;return String(at);
})()"""

/** Presses the way a finger does, for pages that listen to more than the click itself. */
private const val PRESS_JS = """
e.scrollIntoView({block:'center'});var b=e.getBoundingClientRect(),w=e.ownerDocument.defaultView;
['pointerdown','mousedown','pointerup','mouseup'].forEach(function(n){var C=n.charAt(0)==='p'&&w.PointerEvent?w.PointerEvent:w.MouseEvent;
if(e.isConnected)e.dispatchEvent(new C(n,{bubbles:true,cancelable:true,composed:true,view:w,clientX:b.left+b.width/2,clientY:b.top+b.height/2,button:0,buttons:n.slice(-4)==='down'?1:0,detail:1,isPrimary:true,pointerType:'touch'}));});
if(e.isConnected){if(e.focus)e.focus({preventScroll:true});e.click();}
"""

/** Sets the value the way a keyboard would, so pages that keep their own copy of it notice. */
private const val TYPE_JS = """
e.scrollIntoView({block:'center'});e.focus();var t=tag(e),view=e.ownerDocument.defaultView,told=false;
if(t==='select'){var ok=false;for(var i=0;i<e.options.length;i++){var o=e.options[i];if(o.value===v||norm(o.text)===norm(v)){e.selectedIndex=i;ok=true;break;}}if(!ok)return 'no-option';}
else if(e.isContentEditable){var d=e.ownerDocument;d.getSelection().selectAllChildren(e);told=d.execCommand('insertText',false,v);if(!told)e.innerText=v;}
else{var p=t==='textarea'?view.HTMLTextAreaElement.prototype:view.HTMLInputElement.prototype;var g=Object.getOwnPropertyDescriptor(p,'value');if(g&&g.set)g.set.call(e,v);else e.value=v;}
if(!told)e.dispatchEvent(new Event('input',{bubbles:true,composed:true}));e.dispatchEvent(new Event('change',{bubbles:true}));
"""

private const val ENTER_JS = """
var k={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true,composed:true};
var go=e.dispatchEvent(new KeyboardEvent('keydown',k));e.dispatchEvent(new KeyboardEvent('keypress',k));e.dispatchEvent(new KeyboardEvent('keyup',k));
if(go&&e.form&&e.isConnected){if(e.form.requestSubmit)e.form.requestSubmit();else e.form.submit();}
"""

private fun onElement(ref: Int, act: String) =
    "(function(){$PAGE_JS var e=(window.__hermesRefs||[])[$ref];if(!e||!e.isConnected)return 'gone';$act return 'ok';})()"

internal fun pressScript(ref: Int): String = onElement(ref, PRESS_JS)

/** Ticks or clears a box; one that already stands as wanted is left alone. */
internal fun tickScript(ref: Int, on: Boolean): String = onElement(ref, "if(!!e.checked!==$on){$PRESS_JS}")

/** [quoted] is the text as a JSON string. */
internal fun typeScript(ref: Int, quoted: String, enter: Boolean): String = onElement(ref, "var v=$quoted;$TYPE_JS${if (enter) ENTER_JS else ""}")

internal fun enterScript(ref: Int): String = onElement(ref, "e.focus();$ENTER_JS")

internal fun scrollScript(up: Boolean): String =
    "(function(){window.scrollBy(0,${if (up) "-" else ""}window.innerHeight*0.85);return 'ok'})()"

/**
 * On a search page: what was found, with the address of each, so that several of them can be opened one after
 * another. At most two from one website, since the point of several is that they are not the same voice.
 */
internal const val RESULTS_JS = """
function searching(){return /[?&](q|p|query|text)=/.test(location.search)&&/(^|\.)(duckduckgo|google|bing|ecosia|startpage|qwant|yahoo|yandex)\.|^search\.brave\.com/.test(location.host);}
function results(){var out=[],had={},from={},own=location.host.replace(/^(www|html|lite|m)\./,''),l=document.querySelectorAll('a[href]');
for(var i=0;i<l.length&&out.length<8;i++){var u;try{u=new URL(l[i].href);
if(u.host.slice(-own.length)===own){var to=u.searchParams.get('uddg')||u.searchParams.get('url')||(u.pathname==='/url'?u.searchParams.get('q'):'')||'';if(!/^https?:/.test(to))continue;u=new URL(to);}}catch(x){continue;}
if(!/^https?:/.test(u.protocol)||u.host.slice(-own.length)===own)continue;
var h=l[i].querySelector('h1,h2,h3,[role=heading]')||(l[i].closest('h1,h2,h3,[role=heading]')?l[i]:null);if(!h)continue;
var t=String(h.innerText||'').replace(/\s+/g,' ').trim(),k=u.host+u.pathname+u.search;if(!t||had[k]||from[u.host]>1)continue;
had[k]=true;from[u.host]=(from[u.host]||0)+1;out.push({title:t.slice(0,120),url:u.href});}
return out;}
"""

/** The page for the agent: its text from where it is scrolled to, and what can be pressed or filled in. */
internal const val SNAPSHOT_JS = """
(function(){$PAGE_JS$RESULTS_JS
var MAX=90,refs=[],out=[],more=0,all=gather(document,[]),vh=window.innerHeight||800;
for(var i=0;i<all.length;i++){var e=all[i],r=box(e);if(!usable(e))continue;
if(r.bottom<-vh*0.2)continue;if(out.length>=MAX){more++;continue;}
var t=tag(e),l=lab(e);if(!l&&t==='a')continue;
var o={ref:refs.length,kind:kindOf(e),label:l};
if((t==='input'||t==='textarea')&&!ticks(e)&&!sec(e)&&e.value&&e.type!=='submit'&&e.type!=='button')o.value=String(e.value).slice(0,80);
if(ticks(e))o.checked=!!e.checked;
if(t==='select'){o.value=e.options[e.selectedIndex]?e.options[e.selectedIndex].text:'';o.options=Array.prototype.slice.call(e.options,0,20).map(function(x){return x.text.trim().slice(0,40)});}
if(sec(e))o.person_only=true;if(e.disabled)o.disabled=true;
refs.push(e);out.push(o);}
window.__hermesRefs=refs;
var text=document.body?document.body.innerText:'',frames=document.querySelectorAll('iframe,frame');
for(var j=0;j<frames.length;j++){try{var d=frames[j].contentDocument;if(d&&d.body&&seen(frames[j]))text+='\n'+d.body.innerText;}catch(x){}}
text=text.replace(/[ \t]+/g,' ').replace(/\n\s*\n+/g,'\n').trim();
var h=document.documentElement.scrollHeight||1,y=window.scrollY||0;
var from=Math.min(Math.floor(text.length*(y/h)),Math.max(0,text.length-500));
var page={url:location.href,title:document.title};if(searching())page.results=results();
page.text=text.slice(from,from+6000);page.more_text_below=text.length>from+6000;page.elements=out;page.more_elements_below=more;
return JSON.stringify(page);
})()
"""

/** Has the recorder say now what was being typed, before the recording stops. */
internal const val RECORDER_FLUSH_JS = "(function(){if(window.__hermesFlush)window.__hermesFlush();return 'ok';})()"

/** The name the recorder calls the app by. */
internal const val RECORDER_NAME = "HermesTeach"

/**
 * Writes down what the person does: presses, ticks, choices, text (never a password or a card), Enter and
 * scrolling. Only the person's own touches count, not what the page does by itself.
 */
internal const val RECORDER_JS = """
(function(){if(window.__hermesTeach||!window.$RECORDER_NAME)return;window.__hermesTeach=true;
$PAGE_JS
var pending=null,timer=0,touched=0,entered=0,pressed=0;
function send(o){try{$RECORDER_NAME.event(JSON.stringify(o));}catch(x){}}
function say(e,o){var f=facts(e);for(var k in f)o[k]=f[k];send(o);}
function text(e){return String(e.isContentEditable?e.innerText:(e.value||''));}
function path(ev){return ev.composedPath?ev.composedPath():[ev.target];}
function first(ev){var p=path(ev);return p[0]&&p[0].nodeType===1?p[0]:ev.target;}
function editor(e){while(e&&e.isContentEditable&&e.parentElement&&e.parentElement.isContentEditable)e=e.parentElement;return e;}
function pressable(ev){var p=path(ev);for(var i=0;i<p.length;i++){if(p[i].nodeType===1&&p[i].matches(PRESS+',label,option'))return p[i];}
var e=first(ev);if((e.querySelector&&e.querySelector(PRESS))||String(e.innerText||'').length>120)return getComputedStyle(e).cursor==='pointer'?e:null;return e;}
function wrote(e){say(e,{type:'input',value:sec(e)?'':text(e).slice(0,4000)});}
function flush(){clearTimeout(timer);var e=pending;pending=null;if(e)wrote(e);}
function onClick(ev){if(!ev.isTrusted)return;flush();var hit=pressable(ev);if(!hit)return;var e=editor(hit),t=tag(e);
if(t==='select'||t==='option')return;
if(t==='label'&&e.control)return;
if(ticks(e)){setTimeout(function(){say(e,{type:'check',value:e.checked?'on':'off'});},0);return;}
if(t==='input'&&e.type==='file'){say(e,{type:'file'});return;}
if(ev.detail===0&&Date.now()-entered<500)return;
pressed=Date.now();say(e,{type:'click'});}
function onInput(ev){if(!ev.isTrusted)return;var e=editor(first(ev));
if(tag(e)==='select'){var o=e.options[e.selectedIndex];say(e,{type:'choose',value:o?o.text.trim():''});return;}
if(!writes(e))return;if(pending&&pending!==e)flush();pending=e;clearTimeout(timer);timer=setTimeout(flush,500);}
function onKey(ev){if(ev.key!=='Enter'||ev.isComposing||!ev.isTrusted)return;var e=editor(first(ev));if(!writes(e))return;
flush();entered=Date.now();if(tag(e)==='input'){say(e,{type:'key',value:'Enter'});return;}
var before=text(e);setTimeout(function(){if(ev.defaultPrevented||text(e)===before)say(e,{type:'key',value:'Enter'});},0);}
function onSubmit(ev){flush();if(Date.now()-entered<1500||Date.now()-pressed<1500)return;var e=document.activeElement;if(e&&writes(e))say(e,{type:'key',value:'Enter'});}
var from=null,rest=0,down=null;
function onTouch(ev){var y=ev.touches&&ev.touches[0]?ev.touches[0].clientY:0;if(ev.type==='touchstart')down=y;else if(ev.type==='wheel'||(down!==null&&Math.abs(y-down)>24))touched=Date.now();}
function onScroll(ev){if(Date.now()-touched>2500)return;var t=ev.target,y=t.nodeType===9?t.defaultView.scrollY:t.scrollTop;
if(!from||from.t!==t)from={t:t,y:y};from.now=y;clearTimeout(rest);rest=setTimeout(function(){var d=from.now-from.y;from=null;if(Math.abs(d)>window.innerHeight*0.4)send({type:'scroll',value:d>0?'down':'up'});},400);}
function onBlur(){setTimeout(function(){var a=document.activeElement;if(!a||a.tagName!=='IFRAME')return;var own=null;try{own=a.contentDocument;}catch(x){}if(own)return;
var host='';try{host=new URL(a.src).host;}catch(x){}send({type:'frame',label:(a.title||a.getAttribute('aria-label')||host).slice(0,100)});},0);}
function listen(w){var d=null;try{d=w.document;}catch(x){}if(!d||d.__hermesTeach)return;d.__hermesTeach=true;
w.addEventListener('click',onClick,true);w.addEventListener('input',onInput,true);w.addEventListener('keydown',onKey,true);
w.addEventListener('submit',onSubmit,true);w.addEventListener('pagehide',flush,true);w.addEventListener('blur',onBlur);
['touchstart','touchmove','wheel'].forEach(function(n){w.addEventListener(n,onTouch,{capture:true,passive:true});});
w.addEventListener('scroll',onScroll,{capture:true,passive:true});}
function frames(){listen(window);var l=document.querySelectorAll('iframe,frame');for(var i=0;i<l.length;i++){try{if(l[i].contentDocument)listen(l[i].contentWindow);}catch(x){}}}
window.__hermesFlush=flush;frames();setInterval(frames,1500);
})()
"""
