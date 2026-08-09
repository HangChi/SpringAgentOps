import createClient from "openapi-fetch";
import type { components, paths } from "../../shared/api/generated/quality-gate-schema";
import { ApiProblemError } from "../../shared/api/problem";
export type Gate = components["schemas"]["Gate"]; export type GateVersion = components["schemas"]["GateVersion"]; export type GateEvaluation = components["schemas"]["GateEvaluation"]; export type Rule = components["schemas"]["Rule"];
export interface GateApi { list(p:string,s:AbortSignal):Promise<Gate[]>; get(p:string,id:string,s:AbortSignal):Promise<Gate>; versions(p:string,id:string,s:AbortSignal):Promise<GateVersion[]>; evaluations(p:string,id:string,s:AbortSignal):Promise<GateEvaluation[]>; create(p:string,name:string,rules:Rule[]):Promise<Gate>; update(p:string,id:string,name:string,rules:Rule[],expectedVersion:number):Promise<Gate>; activate(p:string,id:string,version:number):Promise<Gate>; evaluate(p:string,id:string,comparisonId:string):Promise<GateEvaluation>; }
export const gateKeys={all:(p:string)=>["projects",p,"quality-gates"] as const,detail:(p:string,id:string)=>["projects",p,"quality-gate",id] as const};
export function createGateApi(baseUrl=typeof window==="undefined"?"":window.location.origin):GateApi { const c=createClient<paths>({baseUrl}); return {
  list:async(p,s)=>(await unwrap(c.GET("/api/v1/projects/{projectId}/quality-gates",{params:{path:{projectId:p},query:{limit:50}},signal:s}))).items,
  get:async(p,id,s)=>unwrap(c.GET("/api/v1/projects/{projectId}/quality-gates/{gateId}",{params:{path:{projectId:p,gateId:id}},signal:s})),
  versions:async(p,id,s)=>(await unwrap(c.GET("/api/v1/projects/{projectId}/quality-gates/{gateId}/versions",{params:{path:{projectId:p,gateId:id},query:{limit:50}},signal:s}))).items,
  evaluations:async(p,id,s)=>(await unwrap(c.GET("/api/v1/projects/{projectId}/quality-gates/{gateId}/evaluations",{params:{path:{projectId:p,gateId:id},query:{limit:50}},signal:s}))).items,
  create:async(p,name,rules)=>unwrap(c.POST("/api/v1/projects/{projectId}/quality-gates",{params:{path:{projectId:p}},body:{name,enabled:true,rules}})),
  update:async(p,id,name,rules,expectedVersion)=>unwrap(c.PUT("/api/v1/projects/{projectId}/quality-gates/{gateId}",{params:{path:{projectId:p,gateId:id}},body:{name,enabled:true,rules,expectedVersion}})),
  activate:async(p,id,version)=>unwrap(c.POST("/api/v1/projects/{projectId}/quality-gates/{gateId}/versions/{version}/activate",{params:{path:{projectId:p,gateId:id,version}}})),
  evaluate:async(p,id,comparisonId)=>unwrap(c.POST("/api/v1/projects/{projectId}/quality-gates/{gateId}/evaluations",{params:{path:{projectId:p,gateId:id}},body:{comparisonId}})),
}; }
async function unwrap<T extends {data?:unknown;error?:unknown;response:Response}>(promise:Promise<T>){const result=await promise;if(result.data!==undefined)return result.data as NonNullable<T["data"]>;const e=result.error as components["schemas"]["Problem"]|undefined;throw new ApiProblemError({status:result.response.status,code:e?.code??"REQUEST_FAILED",message:e?.message??"Quality gate request failed",fields:[]});}
