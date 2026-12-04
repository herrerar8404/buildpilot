package com.acdiorr.buildpilot.dto;
import java.time.Instant;
import java.util.*;
public record StructuralRevisionResponse(Long id,Long revisionNumber,Integer schemaVersion,String ownerIdentity,Instant createdAt,
 Long architectureEpoch,Long currentArchitectureEpoch,String inputHash,String architectureHash,String snapshotHash,
 boolean stale,String stage,String executionState,String verificationState,String reviewState,
 StructuralRevisionRequest input,Map<String,Object> architecture,Map<String,Object> analysisContext,List<String> pending) {}
