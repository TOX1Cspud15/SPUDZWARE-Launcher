public final class CaptureFixture {
 public static void main(String[] args){System.out.println("Java stdout alive before exit");System.err.println("Fabric/Knot fixture stderr before failure");throw new IllegalStateException("host JLI fixture root",new ClassNotFoundException("fixture.Missing"));}
}
