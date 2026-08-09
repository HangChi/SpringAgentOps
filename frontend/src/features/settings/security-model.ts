export const auditIsReadOnly=true;export function normalizedLines(value:string){return [...new Set(value.split(/\r?\n/).map(v=>v.trim()).filter(Boolean))];}
