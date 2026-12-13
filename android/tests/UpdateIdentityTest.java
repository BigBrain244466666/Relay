package com.relaymusic.player;
import java.util.*;
public final class UpdateIdentityTest {
 public static void main(String[] args){Set<String> a=Set.of("a"),b=Set.of("b"),none=Set.of();String p="com.relaymusic.player.full";
 if(UpdateIdentity.error(p,p,602,603,a,a)!=null)throw new AssertionError("valid");
 if(UpdateIdentity.error(p,p,602,603,a,none)!=null)throw new AssertionError("missing archive metadata");
 if(UpdateIdentity.error(p,p,602,603,none,a)!=null)throw new AssertionError("missing installed metadata");
 if(UpdateIdentity.error(p,p,602,603,a,b)==null)throw new AssertionError("wrong signer");
 if(UpdateIdentity.error(p,"other",602,603,a,a)==null)throw new AssertionError("wrong edition");
 if(UpdateIdentity.error(p,p,602,602,a,a)==null)throw new AssertionError("same version");
 if(UpdateIdentity.error(p,p,602,601,a,a)==null)throw new AssertionError("downgrade");
 if(UpdateIdentity.error(p,null,602,603,a,a)==null)throw new AssertionError("missing package");
 System.out.println("8 update identity checks passed");}
}
