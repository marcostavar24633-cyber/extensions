package com.projectmanagerpro

enum class SetupStep { OVERLAY, ACCESS, CONNECTING, READY }

fun setupStep(overlay:Boolean,enabled:Boolean,connected:Boolean)=when {
 !overlay->SetupStep.OVERLAY
 !enabled->SetupStep.ACCESS
 !connected->SetupStep.CONNECTING
 else->SetupStep.READY
}

// Returning without a grant must not send the user straight back to Settings.
fun continueSetup(requested:SetupStep?,actual:SetupStep)=when(requested){
 SetupStep.OVERLAY->actual!=SetupStep.OVERLAY
 SetupStep.ACCESS,SetupStep.CONNECTING->actual==SetupStep.CONNECTING || actual==SetupStep.READY
 else->false
}

fun showAppInfoStep(realme:Boolean,attempted:Boolean,visited:Boolean,step:SetupStep)=
 realme && attempted && !visited && step!=SetupStep.READY && step!=SetupStep.CONNECTING
