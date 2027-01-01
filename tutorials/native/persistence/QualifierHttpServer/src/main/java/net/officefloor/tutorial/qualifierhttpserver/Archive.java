package net.officefloor.tutorial.qualifierhttpserver;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import net.officefloor.plugin.clazz.Qualifier;

/**
 * Qualifies a dependency as being for the archive.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@Qualifier
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.PARAMETER, ElementType.FIELD })
public @interface Archive {
}
// END SNIPPET: tutorial
