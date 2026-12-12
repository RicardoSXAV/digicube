package com.digicube.client;

import com.digicube.Constants;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/** The client dump observes the same provider identity in numeric-keyed and identifier-keyed resources. */
public final class ClientDumpProviderRegressionTest {

    private static int checks;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        Identifier present = Constants.id("cannon_shard"), missing = Constants.id("burn_smoke");
        Object first = new Object(), second = new Object();
        var numeric = new Int2ObjectOpenHashMap<Object>();
        numeric.put(0, first);
        numeric.put(41, second);
        Map<?, Object> numericView = numeric;
        check(ClientDumpScenario.registeredParticleProvider(numericView, present, 0) == first,
                "numeric provider at registry ID zero is unchanged");
        check(ClientDumpScenario.registeredParticleProvider(numericView, present, 41) == second,
                "numeric registry ID selects the stored provider");
        check(ClientDumpScenario.registeredParticleProvider(numericView, missing, 42) == null,
                "a missing numeric provider does not query fastutil with an identifier");
        check(ClientDumpScenario.registeredParticleProvider(new Int2ObjectOpenHashMap<>(), missing, 0) == null,
                "empty numeric resources have no provider");
        check(numeric.size() == 2 && numeric.get(0) == first && numeric.get(41) == second,
                "numeric provider observations do not mutate resources");

        Map<Identifier, Object> identifiers = new HashMap<>();
        identifiers.put(present, first);
        identifiers.put(Constants.id("ink_drip"), second);
        check(ClientDumpScenario.registeredParticleProvider(identifiers, present, 0) == first,
                "identifier resources return the stored provider");
        check(ClientDumpScenario.registeredParticleProvider(identifiers, present, 41) == first,
                "a different numeric registry ID does not change identifier lookup");
        check(ClientDumpScenario.registeredParticleProvider(identifiers, missing, 41) == null,
                "a missing identifier remains missing");
        check(ClientDumpScenario.registeredParticleProvider(new HashMap<Identifier, Object>(), missing, 0) == null,
                "empty identifier resources have no provider");
        check(identifiers.size() == 2 && identifiers.get(present) == first
                        && identifiers.get(Constants.id("ink_drip")) == second,
                "identifier provider observations do not mutate resources");
        check(ClientDumpScenario.registeredParticleProvider(Map.of(new Object(), first), missing, 41) == null,
                "an unrelated key is not mistaken for a particle registration");
        Constants.LOG.info("[client-dump-provider-test] PASS {} checks", checks);
    }
}
