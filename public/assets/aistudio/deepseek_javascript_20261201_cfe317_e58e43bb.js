    function populateWorld(zoneId) {
      while (worldGroup.children.length) worldGroup.remove(worldGroup.children[0]);
      entityMeshes.clear();
      animatedProps.length = 0;
      zone = buildZone(zoneId);

      const isForest = zoneId === 'forest' || zoneId === 'sakura';
      const isSakura = zoneId === 'sakura';
      const isCitadel = zoneId === 'citadel';
      const isHyper = zoneId === 'hyper';
      
      const activeTrackPBR = isForest ? grassForestPBR : isCitadel ? citadelMarblePBR : isHyper ? hyperSpeedwayPBR : grassGreenPBR;
      const activeSlopePBR = isForest ? slopeForestPBR : isHyper ? mesaSandstonePBR : slopeGreenPBR;
      petalGroup.visible = isForest;

      // 1. SKY & ATMOSPHERE
      if (isSakura) {
        skyUniforms.topColor.value.setHex(0xa865ff);   // Vibrant purple top
        skyUniforms.midColor.value.setHex(0xff8ab8);   // Bright pink middle
        skyUniforms.botColor.value.setHex(0xffebf2);   // White-pink horizon
        scene.fog.color.setHex(0xffd1e8);              // Pink fog
        scene.fog.density = 0.0006;                    // Very thin fog for massive draw distance
        waterMat.color.setHex(0xff66a6);               // Pink ocean
      } else if (isForest) {
        skyUniforms.topColor.value.setHex(0x8b5cf6);
        skyUniforms.midColor.value.setHex(0xec4899);
        skyUniforms.botColor.value.setHex(0xfbcfe8);
        scene.fog.color.setHex(0xfce7f3);
        waterMat.color.setHex(0xdb2777);
      } else if (isHyper) {
        skyUniforms.topColor.value.setHex(0x3a105c);
        skyUniforms.midColor.value.setHex(0xe85a34);
        skyUniforms.botColor.value.setHex(0xffcb78);
        scene.fog.color.setHex(0xffa670);
        waterMat.color.setHex(0x223b7a);
      } else if (isCitadel) {
        skyUniforms.topColor.value.setHex(0x0b43ad);
        skyUniforms.midColor.value.setHex(0x3ca0f0);
        skyUniforms.botColor.value.setHex(0xdaf6ff);
        scene.fog.color.setHex(0xa8e4ff);
        waterMat.color.setHex(0x0a86eb);
      } else {
        skyUniforms.topColor.value.setHex(0x1652c2);
        skyUniforms.midColor.value.setHex(0x52b6f7);
        skyUniforms.botColor.value.setHex(0xdfdcff);
        scene.fog.color.setHex(0xb3d9fa);
        waterMat.color.setHex(0x0e7be0);
      }
      refreshSkyEnv();

      // 2. THE GIANT FLOATING ISLAND BASE
      // Instead of a flat plane, we generate a massive island with cliffs and rolling hills
      const islandGeo = new THREE.PlaneGeometry(2400, 2400, 128, 128);
      islandGeo.rotateX(-Math.PI / 2);
      const vPos = islandGeo.attributes.position;
      for (let i = 0; i < vPos.count; i++) {
        const vx = vPos.getX(i);
        const vz = vPos.getZ(i);
        const dist = Math.hypot(vx, vz);
        
        // Create dramatic coastline cliffs and rolling hills
        let h = -12.8 + Math.sin(vx * 0.015) * Math.cos(vz * 0.015) * 14.0 + Math.sin(vx * 0.04 + vz * 0.03) * 4.0;
        
        // Push the edges down into the water to create the island shape
        if (dist > 400) {
          h -= (dist - 400) * 0.15; 
        } else {
          h += Math.max(0, (dist - 200) * 0.05);
        }
        vPos.setY(i, h);
      }
      islandGeo.computeVertexNormals();
      
      const islandMat = new THREE.MeshStandardMaterial({
        map: isForest ? valleyForestPBR.map : valleyGreenPBR.map,
        bumpMap: isForest ? valleyForestPBR.bump : valleyGreenPBR.bump,
        bumpScale: 0.35,
        roughness: 0.88,
        side: THREE.DoubleSide
      });
      const islandMesh = new THREE.Mesh(islandGeo, islandMat);
      islandMesh.receiveShadow = true;
      worldGroup.add(islandMesh);

      // 3. THE MEGA SAKURA FOREST (600 Instanced Trees)
      if (isSakura) {
        const treeGeo = new THREE.PlaneGeometry(14, 14);
        // Offset the pivot to the bottom so they sit on the ground
        treeGeo.translate(0, 7, 0); 
        const treeMat = new THREE.MeshStandardMaterial({ 
          map: sakuraLeafTex, 
          alphaTest: 0.4, 
          side: THREE.DoubleSide, 
          roughness: 0.65,
          color: 0xffb3d9 // Soft pink tint
        });
        
        const instancedTrees = new THREE.InstancedMesh(treeGeo, treeMat, 600);
        instancedTrees.castShadow = true;
        instancedTrees.receiveShadow = true;
        
        const dummy = new THREE.Object3D();
        let placed = 0;
        while (placed < 600) {
          const angle = Math.random() * Math.PI * 2;
          const radius = 50 + Math.random() * 550; 
          const tx = Math.cos(angle) * radius;
          const tz = Math.sin(angle) * radius;
          
          const dist = Math.hypot(tx, tz);
          let ty = -12.8 + Math.sin(tx * 0.015) * Math.cos(tz * 0.015) * 14.0 + Math.sin(tx * 0.04 + tz * 0.03) * 4.0;
          if (dist > 400) ty -= (dist - 400) * 0.15; else ty += Math.max(0, (dist - 200) * 0.05);

          // Only place trees above water and away from the track
          if (ty > -10.0) {
            dummy.position.set(tx, ty, tz);
            dummy.rotation.y = Math.random() * Math.PI;
            dummy.rotation.x = (Math.random() - 0.5) * 0.2;
            dummy.rotation.z = (Math.random() - 0.5) * 0.2;
            dummy.scale.setScalar(0.8 + Math.random() * 0.6);
            dummy.updateMatrix();
            instancedTrees.setMatrixAt(placed, dummy.matrix);
            placed++;
          }
        }
        worldGroup.add(instancedTrees);
      }

      // 4. COLOSSAL FLOATING RUINS
      if (isSakura && pillarGlbTemplate) {
        for (let i = 0; i < 15; i++) {
          const angle = (i / 15) * Math.PI * 2 + Math.random();
          const radius = 200 + Math.random() * 300;
          const rx = Math.cos(angle) * radius;
          const rz = Math.sin(angle) * radius;
          const ry = 30 + Math.random() * 40; // Floating high up

          const pillar = pillarGlbTemplate.clone(true);
          pillar.position.set(rx, ry, rz);
          pillar.scale.setScalar(3.5 + Math.random() * 2.0);
          pillar.rotation.z = (Math.random() - 0.5) * 0.4;
          pillar.rotation.y = Math.random() * Math.PI;
          pillar.castShadow = true;
          worldGroup.add(pillar);
        }
      }

      // 5. TRACK BUILDING (Existing logic preserved)
      const grassMat = new THREE.MeshStandardMaterial({
        map: activeTrackPBR.map,
        bumpMap: activeTrackPBR.bump,
        bumpScale: isCitadel ? 0.14 : 0.25,
        roughness: isCitadel ? 0.35 : isHyper ? 0.45 : 0.86,
        metalness: isHyper ? 0.25 : isCitadel ? 0.12 : 0.0,
        side: THREE.DoubleSide
      });
      const slopeMat = new THREE.MeshStandardMaterial({
        map: activeSlopePBR.map,
        bumpMap: activeSlopePBR.bump,
        bumpScale: 0.42,
        roughness: 0.88,
        side: THREE.DoubleSide
      });
      const bridgeMat = isCitadel
        ? new THREE.MeshStandardMaterial({ color: 0x5ae8ff, transparent: true, opacity: 0.68, roughness: 0.12, metalness: 0.2, side: THREE.DoubleSide })
        : new THREE.MeshStandardMaterial({
            map: woodPBR.map,
            bumpMap: woodPBR.bump,
            bumpScale: 0.28,
            roughness: 0.82,
            side: THREE.DoubleSide
          });

      let grassRows = [];
      let slopeRows = [];
      let bridgeRows = [];

      const flushGrass = () => {
        if (grassRows.length >= 2) worldGroup.add(buildSmoothRibbonMesh(grassRows, grassMat));
        grassRows = [];
      };
      const flushSlope = () => {
        if (slopeRows.length >= 2) worldGroup.add(buildSmoothRibbonMesh(slopeRows, slopeMat));
        slopeRows = [];
      };
      const flushBridge = () => {
        if (bridgeRows.length >= 2) worldGroup.add(buildSmoothRibbonMesh(bridgeRows, bridgeMat));
        bridgeRows = [];
      };

      for (let i = 0; i < zone.samples.length; i++) {
        const a = zone.samples[i];
        const hw = a.halfWidth;

        if (a.isGap) {
          flushGrass(); flushSlope(); flushBridge();
        } else if (a.isBridge) {
          flushGrass(); flushSlope();
          const p0 = a.pos.clone().addScaledVector(a.right, -hw);
          const p1 = a.pos.clone();
          const p2 = a.pos.clone().addScaledVector(a.right, hw);
          bridgeRows.push({ pts: [p0, p1, p2], u: [0, 0.5, 1], v: i * 0.25 });
          if (i % 6 === 0) {
            const postMat = isCitadel ? new THREE.MeshStandardMaterial({ color: 0xffd23f, metalness: 0.7, roughness: 0.25 }) : barkMat;
            const postL = new THREE.Mesh(new THREE.CylinderGeometry(0.14, 0.16, 1.35, 12), postMat);
            postL.position.copy(p0).addScaledVector(a.up, 0.65);
            postL.castShadow = true;
            const postR = postL.clone();
            postR.position.copy(p2).addScaledVector(a.up, 0.65);
            worldGroup.add(postL, postR);
          }
        } else {
          flushBridge();
          const g0 = a.pos.clone().addScaledVector(a.right, -hw * 1.08).addScaledVector(a.up, -0.35);
          const g1 = a.pos.clone().addScaledVector(a.right, -hw * 0.92).addScaledVector(a.up, 0.04);
          const g2 = a.pos.clone();
          const g3 = a.pos.clone().addScaledVector(a.right, hw * 0.92).addScaledVector(a.up, 0.04);
          const g4 = a.pos.clone().addScaledVector(a.right, hw * 1.08).addScaledVector(a.up, -0.35);
          grassRows.push({ pts: [g0, g1, g2, g3, g4], u: [0, 0.1, 0.5, 0.9, 1], v: i * 0.25 });
          
          const s0 = a.pos.clone().addScaledVector(a.right, -hw * 1.15).addScaledVector(a.up, -1.5);
          const s1 = a.pos.clone().addScaledVector(a.right, -hw * 1.08).addScaledVector(a.up, -0.35);
          const s2 = a.pos.clone().addScaledVector(a.right, hw * 1.08).addScaledVector(a.up, -0.35);
          const s3 = a.pos.clone().addScaledVector(a.right, hw * 1.15).addScaledVector(a.up, -1.5);
          slopeRows.push({ pts: [s0, s1, s2, s3], u: [0, 0.2, 0.8, 1], v: i * 0.25 });
        }
      }
      flushGrass(); flushSlope(); flushBridge();

      // 6. TRACK DECORATIONS (Torii Gates, Lanterns)
      for (let i = 50; i < zone.length - 50; i += 60) {
        const sm = zone.samples[i];
        if (sm.isGap || sm.isBridge) continue;
        
        const lat = (i % 120 === 50) ? 1 : -1;
        const pos = sm.pos.clone().addScaledVector(sm.right, sm.halfWidth * 1.4 * lat).addScaledVector(sm.up, -0.2);
        if (isSakura || isForest) {
          worldGroup.add(createToriiGate(pos, sm.forward, sm.up, sm.halfWidth));
        } else if (isCitadel) {
          worldGroup.add(createCitadelArch(pos, sm.forward, sm.up, sm.halfWidth));
        }
      }

      // 7. ENTITY PLACEMENT (Rings, Badniks, etc.)
      const dummy = new THREE.Object3D();
      for (const ent of zone.entities) {
        if (ent.dead) continue;
        
        if (ent.type === 'ring' && ringGlbTemplate) {
          const ring = ringGlbTemplate.clone(true);
          ring.position.copy(ent.pos);
          ring.rotation.y = Math.random() * Math.PI;
          worldGroup.add(ring);
          entityMeshes.set(ent.id, ring);
        } else if (ent.type === 'eggpawn' && eggpawnGlbTemplate) {
          const e = eggpawnGlbTemplate.clone(true);
          e.position.copy(ent.pos);
          e.lookAt(ent.pos.clone().add(zone.samples[Math.min(zone.samples.length - 1, Math.floor(ent.s) + 10)].forward));
          worldGroup.add(e);
          entityMeshes.set(ent.id, e);
        } else if (ent.type === 'beeton' && beetonGlbTemplate) {
          const b = beetonGlbTemplate.clone(true);
          b.position.copy(ent.pos);
          worldGroup.add(b);
          entityMeshes.set(ent.id, b);
        } else if (ent.type === 'spinner' && spinnerGlbTemplate) {
          const s = spinnerGlbTemplate.clone(true);
          s.position.copy(ent.pos);
          worldGroup.add(s);
          entityMeshes.set(ent.id, s);
        } else if (ent.type === 'npc' && ent.npcKind === 'cream') {
          const cream = createCreamStandIn(ent.pos, zone.samples[12].forward);
          worldGroup.add(cream);
          entityMeshes.set(ent.id, cream);
        } else if (ent.type === 'cheese' && cheeseTemplate) {
          const c = cheeseTemplate.clone(true);
          c.position.copy(ent.pos);
          c.userData.baseY = c.position.y;
          worldGroup.add(c);
          entityMeshes.set(ent.id, c);
          window.__cheeseEntityId = ent.id;
        } else if (ent.type === 'prop' && ent.propKind === 'brokenFence' && fenceGlbTemplate) {
          const f = fenceGlbTemplate.clone(true);
          f.position.copy(ent.pos);
          f.position.y -= 0.35;
          f.rotation.y = Math.random() * Math.PI * 2;
          f.rotation.z = (Math.random() - 0.5) * 0.6;
          worldGroup.add(f);
        }
      }

      // 8. CHEESE RESCUE TRIGGER (Add this to your update loop)
      // Make sure this runs inside your animate/update function:
      if (isSakura && !state.cheeseRescued) {
        const cheeseMesh = entityMeshes.get(window.__cheeseEntityId);
        if (cheeseMesh) {
          const time = performance.now() * 0.003;
          cheeseMesh.position.y = cheeseMesh.userData.baseY + Math.sin(time) * 0.15;
          
          if (playerRig.position.distanceTo(cheeseMesh.position) < 2.5) {
            state.cheeseRescued = true;
            spawnBurst(cheeseMesh.position, 0x00e5ff, 32);
            if (typeof triggerStageClear === 'function') triggerStageClear('SAKURA SANCTUARY');
          }
        }
      }
    }