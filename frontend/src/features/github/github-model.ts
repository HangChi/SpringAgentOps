import type{components}from"../../shared/api/generated/github-schema";
export function bindingCommand(value:{installationId:number;suiteId:string;suiteName:string;gateId:string;gateVersion:number}):components["schemas"]["PrCheckConfigurationCommand"]{return{...value,baseBranch:"main",includePaths:[],excludePaths:[],baselineChannel:"main",enabled:true};}
