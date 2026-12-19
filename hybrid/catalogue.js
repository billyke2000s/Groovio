import {Capacitor,registerPlugin} from '@capacitor/core'
const plugin=registerPlugin('GroovioCatalogue')
export const available=Capacitor.getPlatform()==='android'||!!window.groovio
export async function endpoint(){
 if(window.groovio)return window.groovio.endpoint()
 return (await plugin.endpoint()).url
}
export async function request(kind,q=''){
 const r=await fetch(await endpoint()+kind+'?q='+encodeURIComponent(q),{signal:AbortSignal.timeout(60000),referrerPolicy:'no-referrer'})
 if(!r.ok)throw Error('Could not load this selection. Please retry.')
 return r.json()
}
