export function transition(job,event,now=Date.now()){
 if(!job || !event || typeof event.id!=="string" || !event.id || event.id.length>128)throw new Error("Invalid event");
 if(job.lastEvent===event.id)return job;
 const next={...job,lastEvent:event.id,updatedAt:now};
 switch(event.type){
 case "claim":
  if(job.status!=="queued" || job.attempts>=3)throw new Error("Cannot claim");
  return {...next,status:"running",attempts:job.attempts+1,leaseUntil:now+120000,claimId:event.id};
 case "complete":
 case "fail":
  if(job.status!=="running" || event.claimId!==job.claimId || now>=job.leaseUntil)throw new Error("Invalid lease");
  return {...next,status:event.type==="complete"?"completed":"failed",leaseUntil:null};
 case "expire":
  if(job.status!=="running" || now<job.leaseUntil)throw new Error("Lease still active");
  return {...next,status:"uncertain",leaseUntil:null};
 case "cancel":
  if(job.status!=="queued")throw new Error("Cannot cancel active work");
  return {...next,status:"cancelled"};
 default:throw new Error("Unknown event");
 }
}
