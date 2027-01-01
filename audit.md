# YASM — GLTF, Behaviour and GUI Audit

**Audit date:** 2027-01-01  
**Repository:** https://github.com/RukoBlood/YASM  
**Audited branch:** master  
**Target:** Minecraft 1.21.1, NeoForge, Java 21  
**Review type:** Static source and documentation review

---

## 1. Executive Summary

The current YASM codebase has made substantial progress since the previous GLTF audit. The custom glTF pipeline is connected to the character entity renderer, runtime model instances are managed on the client, resource reloads are handled, and the renderer has a clear separation between asset loading, runtime animation state, GPU resources and draw submission.

The most important remaining functional issue is in FOLLOW targeting: the current goal searches for the nearest eligible player instead of following the player who issued the command. In multiplayer this can make a character follow the wrong person.

The behaviour GUI also needs a usability improvement: the “Follow me/Stay” button should display the action it will perform in the current state. The active behaviour state is currently visible through the debug command, but it is not communicated clearly by the GUI itself.

This report incorporates the project owner's clarifications:

- **STAY is intentionally a stop-navigation mode.** It is not intended to anchor the character to a fixed world position. This is not reported as a defect.
- **Alice is not currently a registered mob.** Her entity/model code is a future stub, and the absence of an Alice model asset is intentional. This is not reported as a defect.
- Shape keys and morph-target playback remain out of scope.
- Advanced animation blending is not required for the initial animation system.

No source code was changed as part of this audit.

## 2. Scope and Method

The review covered the GLTF renderer documentation and implementation, entity integration, animation controller, behaviour goals, behaviour network payload, character actions GUI, debug behaviour-state support, smoke-test setup and related documentation.

The review was static. No Gradle build, automated test suite, Minecraft launch or multiplayer runtime session was executed for this audit. Recommendations and code samples below are review guidance, not verified patches.

## 3. Findings Requiring Attention

### 3.1. [P1] FOLLOW targets the nearest player instead of the command issuer

**Affected areas:** GoalFollowPlayer, EntityGirl, GirlBehaviorActionPayload and NetworkBootstrap.

**Current behaviour**

GoalFollowPlayer.canUse() calls findNearestPlayer(). That method searches eligible players in the follow range and chooses the nearest one.

The network action identifies the girl and the requested action, but the entity does not retain the identity of the player who requested FOLLOW. As a result, the goal has no way to distinguish the command issuer from another nearby player.

**Why this is a problem**

In multiplayer, player A can interact with a girl and request “Follow me”, but if player B is closer when the goal selects a target, the girl can follow player B instead. This violates the expected meaning of the command and can make the behaviour appear unreliable.

**Recommended correction**

Resolve the command issuer on the server from the packet context. Do not accept an arbitrary target UUID supplied by the client. Store the issuer's UUID as the girl's follow target, then make the goal resolve that exact player.

A possible design is:

1. When the server handles a request that switches the girl into FOLLOW mode, obtain the sending player from the server packet context.
2. Store that player's UUID on the entity.
3. Have GoalFollowPlayer resolve only that UUID in the girl's current level.
4. If the target is temporarily unavailable, stop or pause following without silently selecting a different player.
5. Clear or invalidate the target when appropriate. If following should survive a save/reload, persist the UUID in NBT.

**Illustrative entity-side API:**

~~~java
@Nullable
private UUID followTargetId;

public void setFollowTarget(Player player) {
    this.followTargetId = player.getUUID();
}

@Nullable
public UUID getFollowTargetId() {
    return this.followTargetId;
}
~~~

**Illustrative server-side handling:**

~~~java
// Pseudocode: use the actual sender/context API of the registered handler.
ServerPlayer sender = contextPlayer;
EntityGirl girl = resolveGirlOnServer(sender, payload.entityId());

if (girl != null && isValidInteraction(sender, girl)) {
    if (shouldSwitchToFollow(girl, payload.action())) {
        girl.setFollowTarget(sender);
        girl.setBehaviorMode(BehaviorMode.FOLLOW);
    } else {
        girl.setBehaviorMode(BehaviorMode.STAY);
    }
}
~~~

**Illustrative goal target resolution:**

~~~java
@Nullable
private Player resolveFollowTarget() {
    UUID targetId = this.girl.getFollowTargetId();
    if (targetId == null) {
        return null;
    }

    Player player = this.girl.level().getPlayerByUUID(targetId);
    if (player == null || !player.isAlive() || player.isSpectator()) {
        return null;
    }

    return player;
}
~~~

These snippets illustrate the intended data flow; they are not drop-in patches. The final implementation should define what happens when the owner changes dimension, disconnects, dies or becomes unavailable, and should test those cases.

**Acceptance criteria**

- In a two-player test, a girl follows the player who issued the FOLLOW command, even when another player is closer.
- A second player cannot steal the follow target merely by approaching the girl.
- An unavailable target does not cause the girl to switch to an unrelated nearby player.
- The behaviour remains server-authoritative.
- If target persistence is implemented, the target UUID is restored safely after entity reload.

### 3.2. [P2] The behaviour button should reflect the action it will perform

**Affected area:** GirlActionsGUI.

The GUI currently creates a button with the static label “Follow me/Stay”. The underlying action is a toggle between FOLLOW and STAY; when the mode is AUTONOMOUS, the action transitions to FOLLOW.

The debug behaviour-state command can show the current mode, but the GUI itself does not make the next action obvious.

**Recommended correction**

Change the button label according to the entity's current synchronized behaviour mode:

| Current mode | Button label | Result after click |
|---|---|---|
| FOLLOW | Stay | STAY |
| STAY | Follow me | FOLLOW |
| AUTONOMOUS | Follow me | FOLLOW |

Keep the button instance as a field and refresh its message while the screen is open. A separate small status line such as “Current mode: FOLLOW” is also recommended, because it tells the player the current state rather than only the next action.

**Illustrative label method:**

~~~java
private Component getFollowToggleLabel() {
    return switch (girl.getBehaviorMode()) {
        case FOLLOW -> Component.literal("Stay");
        case STAY, AUTONOMOUS -> Component.literal("Follow me");
    };
}
~~~

Refresh the existing button rather than recreating it every frame:

~~~java
@Override
public void tick() {
    super.tick();
    if (followToggleButton != null) {
        followToggleButton.setMessage(getFollowToggleLabel());
    }
}
~~~

The exact field and lifecycle integration should follow the existing MenuButton implementation. If the UI uses translation keys, add the corresponding localization entries instead of hardcoding English text.

**Acceptance criteria**

- The button says “Stay” while the girl is in FOLLOW mode.
- The button says “Follow me” while the girl is in STAY or AUTONOMOUS mode.
- The label updates after a server-confirmed mode change and entity-data synchronization.
- The GUI makes the current mode discoverable without requiring a debug command.

### 3.3. [P2] Validate behaviour command reach on the server

**Affected area:** NetworkBootstrap.

The behaviour packet currently uses a distance check with a 64-block radius. A client can send the packet directly without using the GUI, provided the entity is within that range.

The server must remain authoritative not only for the requested mode but also for whether the sender is allowed to interact with the target entity.

**Recommended correction**

- Use the actual entity-interaction reach appropriate to the game/version rather than a broad fixed 64-block radius.
- Validate that the entity exists, is alive/eligible, belongs to the sender's current level and is the expected YASM entity type.
- Consider line-of-sight or the same interaction checks used by the normal entity interaction path.
- Resolve the command issuer from the server context and use that identity for FOLLOW target assignment; never trust a client-provided UUID as proof of identity.

This is a security and consistency hardening recommendation. It is separate from the nearest-player targeting defect above.

**Acceptance criteria**

- A direct packet sent from outside normal interaction reach is rejected.
- A player cannot issue behaviour commands against an entity in another level.
- Invalid entity IDs and invalid actions are safely rejected.
- The server remains the sole authority for behaviour state and follow-target assignment.

## 4. Animation System — Current Status and Remaining Work

### 4.1. What is already implemented

The current GLTF pipeline includes:

- JSON .gltf loading with external buffers and textures, plus supported data: URIs.
- Scene graph, node transforms, meshes, materials, skins and animation data loading.
- Animation channels for translation, rotation and scale.
- STEP, LINEAR and CUBICSPLINE interpolation.
- Quaternion SLERP for linear rotation interpolation.
- Cubic Hermite interpolation.
- Runtime SkeletonPose and per-instance AnimationController.
- GPU skinning with a documented limit of 128 joints per skin and four influences per vertex.
- Client tick integration for advancing runtime model instances.

The animation controller is deliberately simple and plays one clip per model instance. This matches the current project scope; cross-fading and advanced blending are not required at this stage.

### 4.2. Why the example character does not animate

The bundled example-girl GLTF asset currently contains no animation clips. A model with an empty animations array has nothing for the controller to play.

A new runtime instance also does not automatically start an arbitrary clip. A model asset needs authored clips, and gameplay code needs to select and start the appropriate clip.

### 4.3. Recommended next steps

1. Export a small Blender test model with at least two named clips, for example idle and walk.
2. Verify that both clips load and can be selected by name/index.
3. Start idle by default for a character with no movement.
4. Switch to walk while the character is navigating, then return to idle when movement stops.
5. Define how animation selection and playback state are synchronized to clients in multiplayer.
6. Add tests for clip selection, looping, stop/restart, pause/resume, playback speed and pose updates.

The current PlayAnimationAction/scene action path is not a finished gameplay animation trigger. It should remain clearly marked as scaffolding until it can request a real clip on the correct runtime instance and the desired client synchronization behaviour is implemented.

**Out of scope:** shape keys, morph-target playback, facial blend shapes, blend trees and advanced animation blending. These should not be added merely to address the current missing-animation experience.

## 5. Behaviour System — Clarifications and Assessment

### 5.1. STAY is not a defect

The owner confirmed that STAY is intentionally designed to stop navigation rather than anchor the character to a world position.

Therefore, the fact that collision, knockback or other game physics may still displace the entity is **not** considered a bug in this audit. The implementation and documentation should continue to describe STAY as a stop-navigation behaviour, not as a positional anchor.

### 5.2. Existing behaviour strengths

- Behaviour modes are stored in synchronized entity data.
- Behaviour mode is persisted in entity NBT.
- AI decisions are performed server-side.
- FOLLOW uses distance hysteresis to avoid excessive start/stop oscillation.
- Switching modes stops the current navigation path.
- FOLLOW, STAY and AUTONOMOUS have distinct responsibilities.

The nearest-player selection in FOLLOW is the main semantic issue; it should be fixed by binding the target to the command issuer, not by rewriting the whole goal system.

## 6. GUI and Deferred Actions

The current character actions screen has a clear separation between the profile card, behaviour controls and special actions. It keeps the world visible, uses vanilla button interaction and provides a readable slide-in presentation.

The behaviour buttons are connected to server requests. The special actions Strip, action 1 and action 2 remain explicit stubs that close the menu and show a developer notice.

That is acceptable for unfinished gameplay features, provided the UI continues to communicate that they are not implemented. They should not be counted as completed functionality.

The most useful immediate GUI improvements are:

1. Dynamic FOLLOW/STAY button label.
2. Visible current behaviour status.
3. Localization keys for user-facing labels.
4. GUI tests or a manual test checklist for mode changes and server synchronization.

## 7. Alice Entity — Explicitly Excluded from Defect List

The owner clarified that Alice is not yet registered as a mob and that the current Alice-related code is only a future stub. Her model has not been created.

Consequently, the absence of an Alice GLTF resource is intentional at this stage and is **not** a defect in this audit. When Alice implementation begins, entity registration, attributes, renderer/model resource and behaviour integration should be reviewed together.

## 8. Documentation Issues

The technical renderer README is currently the strongest source of truth for the GLTF pipeline. It documents the loader, runtime pose, animation controller, skinning, visibility, render queue, GPU backend, entity integration and known limitations in useful detail.

A few user-facing documents should be aligned with the current implementation:

### 8.1. Update docs/MODEL_RESOURCE_CONVENTION.md

The document should no longer describe entity/runtime integration as pending if it is already implemented. It should point to the current GltfModelManager and generic GirlEntityRenderer flow.

### 8.2. Update docs/girls/examplegirl.md

The statement that all GUI buttons are stubs is outdated. The FOLLOW/STAY and AUTONOMOUS behaviour buttons are connected; only the special actions remain stubs.

### 8.3. Mark legacy GLTF documents as historical

Older planning documents and the previous audit contain findings that have since been addressed. Add a clear note near the top of superseded documents, for example:

> **Historical document:** This plan/audit describes an earlier implementation state. For the current architecture and implementation status, see src/main/java/ru/progrevgoev/yasm/render/README.md.

This prevents future contributors and coding agents from treating resolved issues as current work.

## 9. Testing Recommendations

The smoke-test suite is now wired into Gradle's check lifecycle. Existing coverage for GLTF loading, animation sampling/runtime playback, skinning, visibility, packing and render-pass ordering is a strong foundation.

The main missing coverage identified by this review is in behaviour/network/UI semantics.

| Area | Test |
|---|---|
| FOLLOW targeting | Two players nearby; verify the command issuer is followed |
| FOLLOW targeting | A closer non-issuer must not steal the target |
| FOLLOW lifecycle | Target disconnects, dies or changes dimension |
| FOLLOW persistence | Target UUID behaviour after entity save/reload, if persistence is intended |
| Packet validation | Reject out-of-reach and cross-level requests |
| Mode transitions | FOLLOW ↔ STAY and AUTONOMOUS → FOLLOW |
| GUI | Correct action label for each current mode |
| GUI sync | Label/status updates after server state synchronization |
| Animation integration | Authored Blender clips load and play on a real entity |
| Multiplayer animation | Clip selection/state is consistent across clients |

The automated smoke tests should cover logic that can be tested without Minecraft rendering. The remaining integration cases should be documented as manual in-game tests if they cannot be exercised by the current test harness.

## 10. Previous Audit Items That Have Been Addressed

The following improvements are present in the current source compared with the earlier GLTF audit:

- GLTF rendering is integrated through GltfModelManager and GirlEntityRenderer.
- Client tick updates runtime model instances.
- Resource reload recreates renderer/loader state and clears relevant caches.
- BLEND primitives are sorted back-to-front by camera-space depth using primitive bounds centres.
- Skin joint limits are validated before GPU upload.
- OpenGL state is backed up and restored rather than reset to assumed defaults.
- glTF sampler defaults and unsupported mipmap filtering are handled.
- TEXCOORD accessor formats are validated according to the supported glTF formats.
- Smoke tests are included in Gradle's check lifecycle.

These changes show that the previous audit was acted upon and that the rendering implementation has matured.

## 11. Overall Evaluation

### Strengths

- **Clear architecture:** loading, immutable model data, runtime instances, animation, visibility and GPU rendering have distinct responsibilities.
- **Real entity integration:** the GLTF pipeline is no longer an isolated renderer prototype.
- **Broad glTF coverage for the project's needs:** materials, textures, scene hierarchy, skins and basic skeletal animation are represented.
- **Thoughtful validation:** malformed accessors, indices, animation data and joint limits are checked.
- **Rendering discipline:** transparent pass ordering, sampler handling and GL state restoration are addressed.
- **Independent character state:** entities can share immutable model data while owning separate runtime pose and visibility state.
- **Useful technical documentation:** the renderer README is detailed enough to guide future implementation work.
- **Scope control:** GLB, PBR, morph targets and advanced animation blending are not being added without a project requirement.

### Weaknesses

- **FOLLOW semantics are incorrect for multiplayer:** the goal targets the nearest player rather than the command issuer.
- **The behaviour GUI is ambiguous:** the toggle label does not show the next action or current state.
- **Network interaction validation is broader than necessary:** the current 64-block range should be tightened to normal interaction reach.
- **Gameplay animation integration is incomplete:** clips can be loaded and sampled, but the example asset has no clips and gameplay triggers/synchronization are unfinished.
- **Behaviour and GUI tests are limited:** the renderer has more automated coverage than the player-facing interaction system.
- **Some documentation is stale:** a few pages still describe earlier implementation status.

### Score

**Overall technical assessment: 7.5/10**

The GLTF renderer and its integration are now a solid foundation for YASM's focused character-rendering goals. The score is held back mainly by the FOLLOW target bug, the ambiguous behaviour GUI, unfinished gameplay animation wiring and limited behaviour/network test coverage—not by intentionally omitted features such as GLB, shape keys or PBR.

This score reflects a static source review, not a verified runtime quality score. A successful in-game multiplayer test of the behaviour fixes and a Blender-authored animation integration test would provide stronger evidence for a higher rating.

## 12. Recommended Implementation Order

1. Fix FOLLOW so it stores and follows the server-verified command issuer.
2. Tighten server-side behaviour packet interaction validation.
3. Make the FOLLOW/STAY button label dynamic and show the current mode in the GUI.
4. Add behaviour and packet tests for multiplayer targeting and mode transitions.
5. Add real idle/walk clips to the example Blender asset and verify playback.
6. Implement gameplay animation selection and define client synchronization.
7. Refresh stale documentation and mark superseded audit/plan documents as historical.

---

**Audit prepared with assistance from ChatGPT GPT-6.**
