package com.projectmanagerpro

/** A deferred request never authorizes switching in a different window or active session. */
internal object DeferredModelPolicy {
 fun permits(attached:Boolean,running:Boolean,editing:Boolean,sameService:Boolean,
             sameBinding:Boolean,sameForeground:Boolean):Boolean =
  attached && !running && !editing && sameService && sameBinding && sameForeground
}
