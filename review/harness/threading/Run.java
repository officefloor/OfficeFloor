package scratch;
import org.junit.platform.launcher.*;
import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.*;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
public class Run {
	public static void main(String[] a) throws Exception {
		LauncherDiscoveryRequest req = LauncherDiscoveryRequestBuilder.request().selectors(selectClass(Class.forName(a[0]))).build();
		Launcher l = LauncherFactory.create();
		SummaryGeneratingListener s = new SummaryGeneratingListener();
		l.execute(req, s);
		s.getSummary().printTo(new java.io.PrintWriter(System.out));
		s.getSummary().printFailuresTo(new java.io.PrintWriter(System.out), 30);
		System.exit(0);
	}
}
