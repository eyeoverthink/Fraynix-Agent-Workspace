'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { _electron } = require('playwright');

async function main() {
    const temporary=await fs.mkdtemp(path.join(os.tmpdir(),'Fraynix startup recovery '));
    const entry=path.join(temporary,'launch.cjs');
    const main=path.resolve(__dirname,'../main.cjs');
    const surfaces=path.resolve(__dirname,'../surfaces.cjs');
    const wrapper=[
        "'use strict';",
        "const Module=require('node:module');",
        "const electron=require('electron');",
        "const original=Module._load;",
        "global.startupPreviewFailures=0;",
        "class PreviewFailure extends electron.WebContentsView {",
        "  constructor(options){",
        "    super(options);",
        "    const contents=this.webContents;",
        "    const load=contents.loadURL.bind(contents);",
        "    contents.loadURL=(url,...args)=>{",
        "      if(String(url).includes('/artifact/') && global.startupPreviewFailures===0){",
        "        global.startupPreviewFailures++;",
        "        return Promise.reject(Error('ERR_NO_BUFFER_SPACE (-176) loading local artifact'));",
        "      }",
        "      return load(url,...args);",
        "    };",
        "  }",
        "}",
        "Module._load=function(name,parent,...args){",
        "  const loaded=original.call(this,name,parent,...args);",
        "  if(name==='electron' && parent?.filename==="+JSON.stringify(surfaces)+")",
        "    return {...loaded,WebContentsView:PreviewFailure};",
        "  return loaded;",
        "};",
        "require("+JSON.stringify(main)+");",
    ].join('\n');
    await fs.writeFile(entry,wrapper,'utf8');
    let app;
    try {
        const env={...process.env,FRAYNIX_WORKSPACE_PROJECT:path.join(temporary,'project'),
            FRAYNIX_WORKSPACE_TEST:'1',FRAYNIX_WORKSPACE_OFFLINE:'1',FRAYNIX_WORKSPACE_PERSISTENT:'0'};
        delete env.ELECTRON_RUN_AS_NODE;
        const flags=process.platform==='linux'?['--no-sandbox','--disable-dev-shm-usage']:[];
        app=await _electron.launch({args:[...flags,entry],env,timeout:60000});
        await app.firstWindow();
        await app.evaluate(async()=>{
            const deadline=Date.now()+25000;
            while(!global.workspaceTest && Date.now()<deadline)await new Promise(resolve=>setTimeout(resolve,100));
            if(!global.workspaceTest)throw Error('The desktop did not recover after the preview failure.');
        });
        assert.equal(await app.evaluate(()=>global.startupPreviewFailures),1);
        const artifacts=await app.evaluate(async()=> (await global.workspaceTest.api('/api/state')).artifacts);
        assert.equal(artifacts.length,1);
        assert.equal(artifacts[0].title,'Welcome canvas');
        assert.equal(artifacts[0].version,1);
        const loaded=await app.evaluate(()=>global.workspaceTest.canvasRead('location.pathname'));
        assert.equal(loaded,'/artifact/'+artifacts[0].id+'/1/index.html');
        console.log('Startup recovered the actual welcome canvas after one injected socket error and kept one artifact.');
    } finally {
        if(app)await app.close();
        await fs.rm(temporary,{recursive:true,force:true});
    }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
