// Run with Node; exercise the actual client label layout against the included map.
const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const src=fs.readFileSync('web/client.js','utf8');
const towns=fs.readFileSync('vechta-world/towns.tsv','utf8').trim().split('\n').map(l=>{let [label,x,z,rank]=l.split('\t');return {label,x:+x,z:+z,rank:+rank}});
let ctx={W:1006,H:1026,zoom:.016,towns,Math,Map,Set};vm.createContext(ctx);vm.runInContext(src.slice(src.indexOf('function mapLabels('),src.indexOf('function drawMap(')),ctx);
let names=[];let g={measureText:s=>({width:s.length*7}),beginPath(){},arc(){},fill(){},strokeText(){},fillText(s){names.push(s)}};
for(let zoom of [.002,.009,.016,.06,.3]){ctx.zoom=zoom;names=[];let boxes=ctx.mapLabels(g,{roads:[]},x=>503+(x+51000)*zoom,z=>513+(z+7000)*zoom);for(let i=0;i<boxes.length;i++)for(let j=i+1;j<boxes.length;j++){let a=boxes[i],b=boxes[j];assert(!(a.x<b.x+b.w&&a.x+a.w>b.x&&a.y<b.y+b.h&&a.y+a.h>b.y));}if(zoom===.016){assert(names.includes('Vechta'));assert(names.includes('Lohne'));}console.log(`zoom ${zoom}: ${boxes.length} collision-free labels`)}
