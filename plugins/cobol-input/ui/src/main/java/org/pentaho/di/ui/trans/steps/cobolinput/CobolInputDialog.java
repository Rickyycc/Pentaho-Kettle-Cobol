package org.pentaho.di.ui.trans.steps.cobolinput;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.pentaho.di.core.annotations.PluginDialog;
import org.pentaho.di.trans.TransMeta;
import org.pentaho.di.trans.step.BaseStepMeta;
import org.pentaho.di.trans.step.StepDialogInterface;
import org.pentaho.di.trans.steps.cobolinput.CobolInputMeta;
import org.pentaho.di.ui.trans.step.BaseStepDialog;

@PluginDialog( id = "CobolInput", pluginType = PluginDialog.PluginType.STEP )
public class CobolInputDialog extends BaseStepDialog implements StepDialogInterface {
  private final CobolInputMeta input;
  private Text stepName;
  private Text filename;
  private Text copybookFilename;
  private Text encoding;

  public CobolInputDialog( Shell parent, Object in, TransMeta transMeta, String stepname ) {
    super( parent, (BaseStepMeta) in, transMeta, stepname );
    input = (CobolInputMeta) in;
  }

  @Override
  public String open() {
    Shell parent = getParent();
    Display display = parent.getDisplay();
    shell = new Shell( parent, SWT.DIALOG_TRIM | SWT.RESIZE );
    props.setLook( shell );
    setShellImage( shell, input );
    shell.setText( "COBOL Input" );
    shell.setLayout( new GridLayout( 3, false ) );

    addLabel( "Step name" );
    stepName = addText( stepname, 2 );
    addFileRow( "Data file", input.getFilename(), false );
    addFileRow( "COPYBOOK", input.getCopybookFilename(), true );
    addLabel( "Charset" );
    encoding = addText( input.getEncoding(), 2 );

    Button ok = new Button( shell, SWT.PUSH );
    ok.setText( "OK" );
    Button cancel = new Button( shell, SWT.PUSH );
    cancel.setText( "Cancel" );
    new Label( shell, SWT.NONE );
    ok.addListener( SWT.Selection, event -> saveAndClose() );
    cancel.addListener( SWT.Selection, event -> shell.dispose() );
    shell.setDefaultButton( ok );
    shell.pack();
    shell.open();

    while ( !shell.isDisposed() ) {
      if ( !display.readAndDispatch() ) {
        display.sleep();
      }
    }
    return stepname;
  }

  private void addFileRow( String labelText, String value, boolean copybook ) {
    addLabel( labelText );
    Text path = addText( value, 1 );
    Button browse = new Button( shell, SWT.PUSH );
    browse.setText( "Browse..." );
    browse.addListener( SWT.Selection, event -> {
      FileDialog dialog = new FileDialog( shell, SWT.OPEN );
      dialog.setFileName( path.getText() );
      String selected = dialog.open();
      if ( selected != null ) {
        path.setText( selected );
      }
    } );
    if ( copybook ) {
      copybookFilename = path;
    } else {
      filename = path;
    }
  }

  private void addLabel( String value ) {
    Label label = new Label( shell, SWT.NONE );
    label.setText( value );
  }

  private Text addText( String value, int horizontalSpan ) {
    Text text = new Text( shell, SWT.BORDER | SWT.SINGLE );
    text.setText( value == null ? "" : value );
    text.setLayoutData( new GridData( SWT.FILL, SWT.CENTER, true, false, horizontalSpan, 1 ) );
    return text;
  }

  private void saveAndClose() {
    stepname = stepName.getText();
    input.setFilename( filename.getText() );
    input.setCopybookFilename( copybookFilename.getText() );
    input.setEncoding( encoding.getText() );
    input.setChanged();
    shell.dispose();
  }
}