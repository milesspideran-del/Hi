    function createCreamStandIn(pos, rightVec) {
      const g = new THREE.Group();
      const creamFur = new THREE.MeshStandardMaterial({ color: 0xfff2d6, roughness: 0.6 });
      const orangeAccent = new THREE.MeshStandardMaterial({ color: 0xff8a3d, roughness: 0.5 });
      const dressMat = new THREE.MeshStandardMaterial({ color: 0xff6b9d, roughness: 0.55 });

      const body = new THREE.Mesh(new THREE.CapsuleGeometry(0.28, 0.55, 8, 12), dressMat);
      body.position.y = 0.55;
      const head = new THREE.Mesh(new THREE.SphereGeometry(0.34, 20, 16), creamFur);
      head.position.y = 1.15;
      const earL = new THREE.Mesh(new THREE.CapsuleGeometry(0.09, 0.28, 6, 8), creamFur);
      earL.position.set(-0.18, 1.62, 0); earL.rotation.z = 0.25;
      const earR = earL.clone(); earR.position.x = 0.18; earR.rotation.z = -0.25;
      const tuft = new THREE.Mesh(new THREE.SphereGeometry(0.12, 10, 8), orangeAccent);
      tuft.position.set(0, 1.42, 0.12);
      
      g.add(body, head, earL, earR, tuft);
      g.position.copy(pos);
      g.lookAt(pos.clone().add(rightVec)); 
      return g;
    }