package org.pentaho.di.trans.steps.cobolinput;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.vfs2.FileObject;
import org.pentaho.di.core.CheckResult;
import org.pentaho.di.core.CheckResultInterface;
import org.pentaho.di.core.annotations.Step;
import org.pentaho.di.core.bowl.Bowl;
import org.pentaho.di.core.database.DatabaseMeta;
import org.pentaho.di.core.exception.KettleException;
import org.pentaho.di.core.exception.KettleStepException;
import org.pentaho.di.core.exception.KettleXMLException;
import org.pentaho.di.core.row.RowMetaInterface;
import org.pentaho.di.core.row.ValueMetaInterface;
import org.pentaho.di.core.row.value.ValueMetaBigNumber;
import org.pentaho.di.core.row.value.ValueMetaString;
import org.pentaho.di.core.variables.VariableSpace;
import org.pentaho.di.core.vfs.KettleVFS;
import org.pentaho.di.core.xml.XMLHandler;
import org.pentaho.di.repository.ObjectId;
import org.pentaho.di.repository.Repository;
import org.pentaho.di.resource.ResourceEntry;
import org.pentaho.di.resource.ResourceEntry.ResourceType;
import org.pentaho.di.resource.ResourceReference;
import org.pentaho.di.trans.Trans;
import org.pentaho.di.trans.TransMeta;
import org.pentaho.di.trans.step.BaseStepMeta;
import org.pentaho.di.trans.step.StepDataInterface;
import org.pentaho.di.trans.step.StepInterface;
import org.pentaho.di.trans.step.StepMeta;
import org.pentaho.di.trans.step.StepMetaInterface;
import org.pentaho.metastore.api.IMetaStore;
import org.w3c.dom.Node;

@Step( id = "CobolInput", name = "COBOL Input", description = "Read fixed-length COBOL records",
  categoryDescription = "i18n:org.pentaho.di.trans.step:BaseStep.Category.Input" )
public class CobolInputMeta extends BaseStepMeta implements StepMetaInterface {
  private String filename;
  private String copybookFilename;
  private String encoding;

  @Override
  public void setDefault() {
    filename = "";
    copybookFilename = "";
    encoding = "Cp037";
  }

  @Override
  public void loadXML( Node stepNode, List<DatabaseMeta> databases, IMetaStore metaStore ) throws KettleXMLException {
    filename = XMLHandler.getTagValue( stepNode, "filename" );
    copybookFilename = XMLHandler.getTagValue( stepNode, "copybook_filename" );
    encoding = XMLHandler.getTagValue( stepNode, "encoding" );
    if ( encoding == null || encoding.isEmpty() ) {
      encoding = "Cp037";
    }
  }

  @Override
  public String getXML() {
    StringBuilder xml = new StringBuilder();
    xml.append( XMLHandler.addTagValue( "filename", filename ) );
    xml.append( XMLHandler.addTagValue( "copybook_filename", copybookFilename ) );
    xml.append( XMLHandler.addTagValue( "encoding", encoding ) );
    return xml.toString();
  }

  @Override
  public void readRep( Repository repository, IMetaStore metaStore, ObjectId stepId, List<DatabaseMeta> databases )
    throws KettleException {
    filename = repository.getStepAttributeString( stepId, "filename" );
    copybookFilename = repository.getStepAttributeString( stepId, "copybook_filename" );
    encoding = repository.getStepAttributeString( stepId, "encoding" );
    if ( encoding == null || encoding.isEmpty() ) {
      encoding = "Cp037";
    }
  }

  @Override
  public void saveRep( Repository repository, IMetaStore metaStore, ObjectId transformationId, ObjectId stepId )
    throws KettleException {
    repository.saveStepAttribute( transformationId, stepId, "filename", filename );
    repository.saveStepAttribute( transformationId, stepId, "copybook_filename", copybookFilename );
    repository.saveStepAttribute( transformationId, stepId, "encoding", encoding );
  }

  @Override
  public void getFields( Bowl bowl, RowMetaInterface rowMeta, String origin, RowMetaInterface[] info,
    StepMeta nextStep, VariableSpace space, Repository repository, IMetaStore metaStore ) throws KettleStepException {
    try {
      for ( CobolCopybookParser.Field field : loadLayout( bowl, space ).getFields() ) {
        String fieldName = field.getGroupPath() + "_" + field.getName();
        ValueMetaInterface valueMeta = field.getDigits() == 0
          ? new ValueMetaString( fieldName ) : new ValueMetaBigNumber( fieldName );
        valueMeta.setLength( field.getDigits() == 0 ? field.getByteLength() : field.getDigits() );
        valueMeta.setPrecision( field.getScale() );
        valueMeta.setOrigin( origin );
        rowMeta.addValueMeta( valueMeta );
      }
    } catch ( Exception e ) {
      throw new KettleStepException( "Unable to read COBOL COPYBOOK", e );
    }
  }

  CobolCopybookParser.Layout loadLayout( Bowl bowl, VariableSpace space ) throws Exception {
    String resolvedFilename = space.environmentSubstitute( copybookFilename );
    FileObject file = KettleVFS.getInstance( bowl ).getFileObject( resolvedFilename, space );
    try ( InputStream input = file.getContent().getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream() ) {
      byte[] buffer = new byte[8192];
      int count;
      while ( ( count = input.read( buffer ) ) >= 0 ) {
        output.write( buffer, 0, count );
      }
      String copybook = new String( output.toByteArray(), StandardCharsets.UTF_8 );
      return new CobolCopybookParser().parse( copybook );
    }
  }

  @Override
  public void check( List<CheckResultInterface> remarks, TransMeta transMeta, StepMeta stepMeta,
    RowMetaInterface prev, String[] input, String[] output, RowMetaInterface info, VariableSpace space,
    Repository repository, IMetaStore metaStore ) {
    if ( input != null && input.length > 0 ) {
      remarks.add( new CheckResult( CheckResultInterface.TYPE_RESULT_ERROR,
        "COBOL Input does not accept incoming rows", stepMeta ) );
    } else if ( filename == null || filename.trim().isEmpty() || copybookFilename == null
      || copybookFilename.trim().isEmpty() ) {
      remarks.add( new CheckResult( CheckResultInterface.TYPE_RESULT_ERROR,
        "A data filename and COPYBOOK filename are required", stepMeta ) );
    } else {
      remarks.add( new CheckResult( CheckResultInterface.TYPE_RESULT_OK,
        "COBOL data and COPYBOOK filenames are configured", stepMeta ) );
    }
  }

  @Override
  public StepInterface getStep( StepMeta stepMeta, StepDataInterface stepDataInterface, int copyNr,
    TransMeta transMeta, Trans trans ) {
    return new CobolInput( stepMeta, stepDataInterface, copyNr, transMeta, trans );
  }

  @Override
  public StepDataInterface getStepData() {
    return new CobolInputData();
  }

  @Override
  public List<ResourceReference> getResourceDependencies( TransMeta transMeta, StepMeta stepInfo ) {
    List<ResourceReference> references = new ArrayList<>();
    ResourceReference reference = new ResourceReference( stepInfo );
    references.add( reference );
    addFileDependency( reference, transMeta, filename );
    addFileDependency( reference, transMeta, copybookFilename );
    return references;
  }

  private void addFileDependency( ResourceReference reference, TransMeta transMeta, String path ) {
    if ( path != null && !path.trim().isEmpty() ) {
      reference.getEntries().add( new ResourceEntry( transMeta.environmentSubstitute( path ), ResourceType.FILE ) );
    }
  }

  public String getFilename() {
    return filename;
  }

  public void setFilename( String filename ) {
    this.filename = filename;
  }

  public String getCopybookFilename() {
    return copybookFilename;
  }

  public void setCopybookFilename( String copybookFilename ) {
    this.copybookFilename = copybookFilename;
  }

  public String getEncoding() {
    return encoding;
  }

  public void setEncoding( String encoding ) {
    this.encoding = encoding;
  }
}