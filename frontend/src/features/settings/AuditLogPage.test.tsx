import{describe,expect,it}from"vitest";import{auditIsReadOnly}from"./security-model";describe("audit",()=>{it("is append-only",()=>expect(auditIsReadOnly).toBe(true));});
