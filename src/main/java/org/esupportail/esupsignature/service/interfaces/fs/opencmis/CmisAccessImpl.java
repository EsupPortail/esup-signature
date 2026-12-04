package org.esupportail.esupsignature.service.interfaces.fs.opencmis;

import org.apache.chemistry.opencmis.client.api.*;
import org.apache.chemistry.opencmis.client.runtime.SessionFactoryImpl;
import org.apache.chemistry.opencmis.commons.PropertyIds;
import org.apache.chemistry.opencmis.commons.SessionParameter;
import org.apache.chemistry.opencmis.commons.data.ContentStream;
import org.apache.chemistry.opencmis.commons.enums.BaseTypeId;
import org.apache.chemistry.opencmis.commons.enums.BindingType;
import org.apache.chemistry.opencmis.commons.enums.VersioningState;
import org.apache.chemistry.opencmis.commons.impl.dataobjects.ContentStreamImpl;
import org.esupportail.esupsignature.exception.EsupSignatureFsException;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessService;
import org.esupportail.esupsignature.service.interfaces.fs.FsFile;
import org.esupportail.esupsignature.service.interfaces.fs.UploadActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.activation.MimetypesFileTypeMap;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

public class CmisAccessImpl extends FsAccessService {

	private static final Logger logger = LoggerFactory.getLogger(CmisAccessImpl.class);

	protected Session cmisSession;
	
	protected final String respositoryId;
	
	private final String login;
	
	private final String password;
	
	public CmisAccessImpl(String uri, String login, String password, String respositoryId) {
		super(uri);
		this.login = login;
		this.password = password;
		this.respositoryId = respositoryId;
	}

	private String constructPath(String path) {
		if(path.equals("")) {
			path = cmisSession.getRootFolder().getId();
		} else {
			path = path.replace("cmis://", "/");
		}
		return path;
	}
	
	private CmisObject getCmisObject(String path) {
		this.open();
		try {
			CmisObject cmisObject = cmisSession.getObjectByPath(constructPath(path));
			return cmisObject;
		} catch (Exception e){
			logger.warn("unable to open path : " + path) ;
		}
		return null;
	}

	@Override
	protected void open() {
		if(!this.isOpened()) {
			try {
                cmisSession = createSession(false);
            } catch (Exception exception) {
                logger.error("failed to retrieve cmisSession, repository is not accessible");
            }
        }
    }

    public boolean testConnection() {
        Session session = createSession(true);
        try {
            return session.getRootFolder() != null;
        } finally {
            session.clear();
        }
    }

    private Session createSession(boolean healthCheck) {
        Map<String, String> parameters = new HashMap<>();
        parameters.put(SessionParameter.BINDING_TYPE, BindingType.ATOMPUB.value());
        parameters.put(SessionParameter.ATOMPUB_URL, (uri + "/atom/cmis/").replaceAll("(?<!(http:|https:))//", "/"));
        parameters.put(SessionParameter.REPOSITORY_ID, respositoryId);
        parameters.put(SessionParameter.USER, login);
        parameters.put(SessionParameter.PASSWORD, password);
        if (healthCheck) {
            parameters.put(SessionParameter.CONNECT_TIMEOUT, "1000");
            parameters.put(SessionParameter.READ_TIMEOUT, "1000");
        }
        return SessionFactoryImpl.newInstance().createSession(parameters);
    }

	private boolean isOpened() {
		return cmisSession != null;
	}

	private Object cd(String path) {
		return getCmisObject(path);
	}

	@Override
	public void close() {
		if(cmisSession != null) {
			cmisSession.clear();
			cmisSession = null;
		}
	}


	@Override
	public List<FsFile> listFiles(String path) throws EsupSignatureFsException {
		Folder folder =  (Folder)  getCmisObject(path);
		if(folder != null) {
			logger.info("get file list from : " + folder.getPath());
			ItemIterable<CmisObject> pl = folder.getChildren();
			List<FsFile> fsFiles = new ArrayList<>();
			for (CmisObject cmisObject : pl) {
				if (cmisObject.getBaseType().getBaseTypeId().equals(BaseTypeId.CMIS_DOCUMENT)) {
					FsFile fsFile = toFsFile(cmisObject);
					fsFile.setPath(path);
					fsFiles.add(fsFile);
				}
			}
			return fsFiles;
		} else {
			throw new EsupSignatureFsException("folder does not exist");
		}

	}

	private FsFile toFsFile(CmisObject cmisObject) {
		FsFile fsFile = new FsFile();
		Document document = (Document) cmisObject;
		try (InputStream inputStream = document.getContentStream().getStream()) {
			fsFile.setInputStream(new ByteArrayInputStream(inputStream.readAllBytes()));
		} catch (IOException e) {
			throw new EsupSignatureFsException("Unable to read CMIS document " + document.getName(), e);
		}
		fsFile.setName(document.getName());
		fsFile.setContentType(document.getContentStreamMimeType());
		fsFile.setId(cmisObject.getProperty("nuxeo:pathSegment").getValueAsString());
		fsFile.setCreateBy(cmisObject.getCreatedBy());
		fsFile.setCreateDate(cmisObject.getCreationDate().getTime());
		return fsFile;
	}

	private String createFile(String parentPath, String title, String type) {
    	if(cmisSession != null) {
			title = constructPath(title).replaceFirst("/", "");
			logger.info("try to create : " + title + " in " + parentPath);
			Folder parent = (Folder) getCmisObject(parentPath);
			CmisObject createdObject = null;
			if ("folder".equals(type)) {
				Map<String, String> prop = new HashMap<>();
				prop.put(PropertyIds.OBJECT_TYPE_ID, BaseTypeId.CMIS_FOLDER.value());
				prop.put(PropertyIds.NAME, title);
				prop.put(PropertyIds.OBJECT_ID, title);
				prop.put(PropertyIds.PATH, constructPath(parentPath) + title);
				if (getCmisObject(parentPath + title) == null) {
					cd(parentPath);
					if(parent != null) {
						createdObject = parent.createFolder(prop, null, null, null, cmisSession.getDefaultContext());
					}
				}
			} else if ("file".equals(type)) {
				Map<String, String> prop = new HashMap<String, String>();
				prop.put(PropertyIds.OBJECT_TYPE_ID, BaseTypeId.CMIS_DOCUMENT.value());
				prop.put(PropertyIds.NAME, String.valueOf(title));
				if (getCmisObject(parentPath + title) == null) {
					createdObject = parent.createDocument(prop, null, null, null, null, null, cmisSession.getDefaultContext());
				}
			}
			if (createdObject != null) {
				return parentPath + "/" + title;
			} else {
				return null;
			}
		} else {
    		logger.error("no cmis session when creating : " + title);
    		return null;
		}
	}

	@Override
	public void createURITree(String uri) {
		if(getFileFromURI(uri) == null) {
			String parent = uri.substring(0, uri.lastIndexOf("/"));
			if(getFileFromURI(parent) == null){
				createURITree(parent);
			}
			createFile(parent, uri.substring(uri.lastIndexOf("/")), "folder");
		} else {
			logger.debug(uri + " already exist");
		}
	}

	@Override
	public boolean putFile(String dir, String filename, InputStream inputStream, UploadActionType uploadOption) {
		//must manage the upload option.
		Folder targetFolder = (Folder) getCmisObject(dir);
		if(targetFolder == null) {
			logger.info("creating cmis folder : " + dir);
			createURITree(dir);
			targetFolder = (Folder) getCmisObject(dir);
		}
		Map<String, String> prop = new HashMap<>();
		prop.put(PropertyIds.OBJECT_TYPE_ID, BaseTypeId.CMIS_DOCUMENT.value());
		prop.put(PropertyIds.NAME, String.valueOf(filename));
		String mimeType = new MimetypesFileTypeMap().getContentType(filename);
		ContentStream stream = new ContentStreamImpl(filename, null, mimeType, inputStream);
		Document document = targetFolder.createDocument(prop, stream, VersioningState.NONE, null, null, null, cmisSession.getDefaultContext());
		HashMap<String, String> m = new HashMap<>();
        m.put("cmis:name",filename);
        document.updateProperties(m);
		return true;
	}

	@Override
	public void remove(FsFile fsFile) throws EsupSignatureFsException {
		CmisObject cmisObject = getCmisObject(fsFile.getPath() + fsFile.getId());
		if(cmisObject != null) {
			cmisObject.delete(true);
		} else {
			logger.error("unable to delete file");
			throw new EsupSignatureFsException("unable to delete file, file not exist");
		}
	}

	@Override
	public FsFile getFileFromURI(String uri) {
		CmisObject cmisObject = getCmisObject(uri);
		if(cmisObject != null) {
			if(cmisObject.getType().getParentTypeId().equals("cmis:folder")) {
				return new FsFile();
			}
			return toFsFile(cmisObject);
		}
		return null;
	}

}
