package eu.kanade.tachiyomi.ui.reader.epub

// Store a text offset, not a live DOM Range: switching layouts may replace the document.
internal object ReadingAnchor {
    val capture = """
        (()=>{
          if(!document.body)return null;
          const w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);
          let count=0;
          for(let n;n=w.nextNode();){
            if(!n.data.trim()||n.parentElement.closest('script,style,noscript'))continue;
            const start=count;count+=n.length;
            const b=n.parentElement.getBoundingClientRect();
            if(b.bottom<=0||b.top>=innerHeight||b.right<=0||b.left>=innerWidth)continue;
            const r=document.createRange();r.selectNodeContents(n);
            const line=Array.from(r.getClientRects()).find(a=>a.bottom>1&&a.top<innerHeight&&a.left<innerWidth&&a.right>0&&a.width>0);
            if(!line)continue;
            const p=document.caretRangeFromPoint(Math.max(1,line.left+1),Math.max(1,line.top+line.height/2));
            const off=p&&p.startContainer===n?Math.min(p.startOffset,n.length-1):0;
            r.setStart(n,off);r.setEnd(n,off+1);
            return [start+off,r.getBoundingClientRect().top];
          }return null;
        })()
    """.trimIndent()

    fun restore(raw: String, scroll: Boolean): String {
        val data = org.json.JSONArray(raw)
        val offset = data.getInt(0)
        val top = data.getDouble(1)
        return """
            (()=>{
              if(!document.body||document.readyState!=='complete'||document.fonts?.status==='loading')return;
              let left=$offset;
              const w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);
              for(let n;n=w.nextNode();){
                if(!n.data.trim()||n.parentElement.closest('script,style,noscript'))continue;
                if(left>=n.length){left-=n.length;continue;}
                const r=document.createRange();r.setStart(n,left);r.setEnd(n,left+1);
                const b=r.getBoundingClientRect();
                if($scroll){const dy=b.top-($top);if(Math.abs(dy)>0.5)scrollBy(0,dy);}
                else if(b.left<0||b.left>=innerWidth){scrollBy(Math.floor((b.left+b.width/2)/innerWidth)*innerWidth,0);}
                return;
              }
            })()
        """.trimIndent()
    }
}
