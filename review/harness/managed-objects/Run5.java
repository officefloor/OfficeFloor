package rev;
import org.junit.platform.launcher.*;
import org.junit.platform.launcher.core.*;
import org.junit.platform.launcher.listeners.*;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
public class Run5 {
	public static void main(String[] a) throws Exception {
		LauncherDiscoveryRequest req = LauncherDiscoveryRequestBuilder.request().selectors(selectClass(Class.forName(a[0]))).build();
		SummaryGeneratingListener l = new SummaryGeneratingListener();
		LauncherFactory.create().execute(req, l);
		l.getSummary().printTo(new java.io.PrintWriter(System.out));
		l.getSummary().printFailuresTo(new java.io.PrintWriter(System.out), 15);
	}
}
