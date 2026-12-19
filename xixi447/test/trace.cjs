'use strict'
// Count only, no payloads or identifiers.
Object.defineProperty(process,'connected',{value:true})
process.send=({op,bytes,images})=>{
 if (!['abort','connecting','forbidden','GET','POST'].includes(op)) throw new Error('trace')
 process.stderr.write('447 '+op+' '+(Number(bytes)||0)+' '+(Number(images)||0)+'\n')
}
