package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.projection.jpa.FormProjectionDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.action.PDAction;
import org.apache.pdfbox.pdmodel.interactive.action.PDAnnotationAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.action.PDFormFieldAdditionalActions;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.*;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.FieldType;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.exception.EsupSignatureIOException;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.DataRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.repository.LiveWorkflowStepRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.service.interfaces.workflow.ClassWorkflow;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.esupportail.esupsignature.service.utils.pdf.PdfParameters;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class FormService {

	private static final Logger logger = LoggerFactory.getLogger(FormService.class);

    private final ApplicationContext applicationContext;
	private final FormRepository formRepository;
	private final PdfService pdfService;
	private final UserShareService userShareService;
	private final FieldService fieldService;
	private final WorkflowRepository workflowRepository;
	private final DocumentService documentService;
	private final FieldPropertieService fieldPropertieService;
	private final UserService userService;
	private final SignRequestParamsService signRequestParamsService;
	private final DataRepository dataRepository;
	private final WebUtilsService webUtilsService;
	private final LiveWorkflowStepRepository liveWorkflowStepRepository;
	private final ObjectMapper objectMapper;
	private final MessageSource messageSource;

	public FormService(ApplicationContext applicationContext, FormRepository formRepository, PdfService pdfService, UserShareService userShareService, FieldService fieldService, WorkflowRepository workflowRepository, DocumentService documentService, FieldPropertieService fieldPropertieService, UserService userService, SignRequestParamsService signRequestParamsService, DataRepository dataRepository, WebUtilsService webUtilsService, LiveWorkflowStepRepository liveWorkflowStepRepository, ObjectMapper objectMapper, MessageSource messageSource) {
        this.applicationContext = applicationContext;
        this.formRepository = formRepository;
        this.pdfService = pdfService;
        this.userShareService = userShareService;
        this.fieldService = fieldService;
        this.workflowRepository = workflowRepository;
        this.documentService = documentService;
        this.fieldPropertieService = fieldPropertieService;
        this.userService = userService;
        this.signRequestParamsService = signRequestParamsService;
        this.dataRepository = dataRepository;
        this.webUtilsService = webUtilsService;
        this.liveWorkflowStepRepository = liveWorkflowStepRepository;
        this.objectMapper = objectMapper;
		this.messageSource = messageSource;
	}

    public Form getById(Long formId) {
        Form form = formRepository.findByIdWithWorkflow(formId).orElseThrow();
        if(form.getWorkflow() != null && BooleanUtils.isTrue(form.getWorkflow().getFromCode())) {
            Class<?> clazz = null;
            try {
                clazz = Class.forName("org.esupportail.esupsignature.service.interfaces.workflow.impl." + form.getWorkflow().getName());
            } catch (ClassNotFoundException e) {
                throw new RuntimeException(e);
            }
            ClassWorkflow modelClassWorkflow = (ClassWorkflow) applicationContext.getBean(clazz);
            form.setModelClassWorkflow(modelClassWorkflow);
        }
		return form;
	}

	@Transactional
	public List<Form> getFormsByUser(String userEppn, String authUserEppn){
		Set<Long> formIds = new HashSet<>();
		if(userEppn.equals(authUserEppn)) {
	            formIds.addAll(formRepository.findAuthorizedIdsByRoles(userService.getRoles(userEppn)));
		} else {
			List<UserShare> userShares = userShareService.getUserShares(userEppn, Collections.singletonList(authUserEppn), ShareType.create);
			for(UserShare userShare : userShares) {
				if(userShare.getForm() != null && !userShare.getForm().getDeleted()){
					formIds.add(userShare.getForm().getId());
				}
			}
		}
		if(formIds.isEmpty()) {
			return Collections.emptyList();
		}
		List<Form> forms = formRepository.findByIdInWithWorkflowTags(formIds);
		for(Form form : forms) {
			form.setMessageToDisplay(getHelpMessage(userEppn, form));
		}
		return forms.stream().sorted(Comparator.comparingLong(Form::getId)).collect(Collectors.toList());
	}

	@Transactional
	public Form generateForm(MultipartFile multipartFile, String name, String title, Long workflowId, String prefillType, List<String> roleNames, Boolean publicUsage, String authUserEppn, String managerRole) throws IOException, EsupSignatureRuntimeException {
		if (multipartFile == null || multipartFile.isEmpty()) {
			return createForm(null, name, title, workflowId, prefillType, roleNames, publicUsage, null, null, authUserEppn, managerRole);
		}
		byte[] bytes = multipartFile.getInputStream().readAllBytes();
		Document document = documentService.createDocument(new ByteArrayInputStream(bytes), userService.getSystemUser(), multipartFile.getOriginalFilename(), multipartFile.getContentType());
		Form form = createForm(document, name, title, workflowId, prefillType, roleNames, publicUsage, null, null, authUserEppn, managerRole);
		updateSignRequestParams(form.getId(), new ByteArrayInputStream(bytes));
		return form;
	}

	@Transactional
	public Boolean isFormAuthorized(String userEppn, String authUserEppn, Long id) {
		Form form = getById(id);
		return getFormsByUser(userEppn, authUserEppn).contains(form) && userShareService.checkFormShare(userEppn, authUserEppn, ShareType.create, form);
	}

	public List<Form> getAllForms(List<Tag> selectedTags, Boolean activeVersion){
		List<Form> list = new ArrayList<>();
		formRepository.findAll().forEach(list::add);
        if(activeVersion != null) {
            list = list.stream().filter(f -> f.getActiveVersion().equals(activeVersion)).toList();
        }
        if(selectedTags != null && !selectedTags.isEmpty()) {
            List<Long> selectedTagIds = selectedTags.stream().map(Tag::getId).toList();
            list = list.stream().filter(f -> TagService.matchesTags(f.getTags(), selectedTagIds)).toList();
        }
		return list;
	}

	public List<Form> getAuthorizedToShareForms() {
		List<Form> forms = formRepository.findDistinctByAuthorizedShareTypesIsNotNullAndDeletedIsNullOrDeletedIsFalse();
		forms = forms.stream().filter(form -> !form.getAuthorizedShareTypes().isEmpty()).collect(Collectors.toList());
		return forms;
	}

	@Transactional
	public void updateForm(Long id, Form updateForm, String[] types, boolean updateWorkflow, String authUserEppn) {
		Form form = getById(id);
		User manager = userService.getByEppn(authUserEppn);
		if(!manager.getRoles().contains("ROLE_ADMIN") && form.getManagerRole() != null && manager.getManagersRoles().contains(form.getManagerRole())) {
			form.setPublicUsage(false);
			form.getRoles().clear();
			if(updateForm.getRoles().size() == 1 && updateForm.getRoles().contains(form.getManagerRole())) {
				form.getRoles().addAll(updateForm.getRoles());
			}
		} else {
			form.setPublicUsage(updateForm.getPublicUsage());
			form.getRoles().clear();
			form.getRoles().addAll(updateForm.getRoles());
		}
		form.setPdfDisplay(updateForm.getPdfDisplay());
        form.setRequireDocumentUpload(Boolean.TRUE.equals(updateForm.getRequireDocumentUpload()));
		form.setName(updateForm.getName());
		form.setTitle(updateForm.getTitle());

		form.setPreFillType(updateForm.getPreFillType());
		if(updateWorkflow) {
			if(updateForm.getWorkflow() == null) {
				for(Field field : form.getFields()) {
					field.getWorkflowSteps().clear();
				}
				if(form.getWorkflow() != null) {
					for (WorkflowStep workflowStep : form.getWorkflow().getWorkflowSteps()) {
						workflowStep.getSignRequestParams().clear();
					}
				}
			}
			form.setWorkflow(updateForm.getWorkflow());
		}
		form.setDescription(updateForm.getDescription());
		form.setMessage(updateForm.getMessage());
		form.setHideButton(updateForm.getHideButton());
		form.setAction(updateForm.getAction());
		form.getAuthorizedShareTypes().clear();
		form.setActiveVersion(updateForm.getActiveVersion());
		form.setIsFeatured(updateForm.getIsFeatured());
		List<ShareType> shareTypes = new ArrayList<>();
		if(types != null) {
			for (String type : types) {
				ShareType shareType = ShareType.valueOf(type);
				form.getAuthorizedShareTypes().add(shareType);
				shareTypes.add(shareType);
			}
		}

		List<UserShare> userShares = userShareService.getUserSharesByForm(form);
		for(UserShare userShare : userShares) {
			userShare.getShareTypes().removeIf(shareType -> !shareTypes.contains(shareType));
		}
//		formRepository.save(form);
	}

	@Transactional
	public void updateFormModel(Long id, MultipartFile multipartModel) throws EsupSignatureRuntimeException {
		Form form = getById(id);
		if(multipartModel != null) {
			Document oldModel = form.getDocument();
			form.setDocument(null);
			if(oldModel != null) {
				documentService.delete(oldModel.getId());
			}
			try {
				byte[] tempDocument = multipartModel.getInputStream().readAllBytes();
				List<Field> fields = getFields(new ByteArrayInputStream(tempDocument), form.getWorkflow());
				for(Field field : fields) {
					if(form.getFields().stream().noneMatch(field1 -> field1.getName().equals(field.getName()))) {
						form.getFields().add(field);
					}
				}
				updateSignRequestParams(id, new ByteArrayInputStream(tempDocument));
				Document newModel = documentService.createDocument(new ByteArrayInputStream(tempDocument), userService.getSystemUser(), multipartModel.getOriginalFilename(), multipartModel.getContentType());
				form.setDocument(newModel);
			} catch (IOException | EsupSignatureIOException e) {
				logger.error("unable to modif model", e);
				throw new EsupSignatureRuntimeException("unable to modif model");
			}
		}
	}

	@Transactional
	public void deleteForm(Long formId) {
		Form form = formRepository.findById(formId).get();
		if(form.getDeleted() != null && form.getDeleted()) {
			List<UserShare> userShares = userShareService.getUserSharesByForm(form);
			for (UserShare userShare : userShares) {
				userShareService.delete(userShare);
			}
			nullifyForm(form);
			List<Long> fieldToDelete = form.getFields().stream().map(Field::getId).collect(Collectors.toList());
			form.getFields().clear();
			for (Long fieldId : fieldToDelete) {
				List<FieldPropertie> fieldProperties = fieldPropertieService.getFieldPropertie(fieldId);
				for (FieldPropertie fieldPropertie : fieldProperties) {
					fieldPropertieService.delete(fieldPropertie.getId());
				}
				Field field = fieldService.getById(fieldId);
				List<Form> forms = formRepository.findByFieldsContaining(field);
				if(forms.size() == 0) {
					fieldService.deleteField(field);
				}
			}
			formRepository.delete(form);
		} else {
			form.setDeleted(true);
		}
	}

	@Transactional
	public Form createForm(Document document, String name, String title, Long workflowId, String prefillType, List<String> roleNames, Boolean publicUsage, String[] fieldNames, String[] fieldTypes, String authUserEppn, String managerRole) throws IOException, EsupSignatureRuntimeException {
		Workflow workflow = workflowRepository.findById(workflowId).orElse(null);
		Form form = new Form();
		form.setName(name);
		form.setTitle(title);
		form.setActiveVersion(true);
		if (document == null) {
			if(fieldNames != null && fieldNames.length > 0) {
				int i = 0;
				for (String fieldName : fieldNames) {
					if (fieldTypes != null && fieldTypes.length > 0) {
						form.getFields().add(fieldService.createField(fieldName, workflow, FieldType.valueOf(fieldTypes[i])));
					} else {
						form.getFields().add(fieldService.createField(fieldName, workflow, FieldType.text));
					}
					i++;
				}
			}
		} else {
			form.setFields(getFields(document.getInputStream(), workflow));
		}
		form.setDocument(document);
		User manager = userService.getByEppn(authUserEppn);
		boolean admin = manager.getRoles().contains("ROLE_ADMIN");
		if(!admin && !userService.canManageRole(authUserEppn, managerRole)) {
			throw new AccessDeniedException("managerRole");
		}
		if(managerRole != null) {
			form.setManagerRole(managerRole);
		}
		if(!admin) {
			form.getRoles().clear();
			form.getRoles().add(managerRole);
			form.setPublicUsage(false);
		} else {
			form.getRoles().clear();
			if(roleNames == null) roleNames = new ArrayList<>();
			form.getRoles().addAll(roleNames);
			if(publicUsage == null) publicUsage = false;
			form.setPublicUsage(publicUsage);
		}
		form.setPreFillType(prefillType);
		form.setWorkflow(workflow);
		if(document != null) {
			document.setParentId(form.getId());
		}
		if(fieldTypes != null) {
			form.setPdfDisplay(false);
		}
		formRepository.save(form);
		return form;
	}

	@Transactional
	public void addField(Long formId, String[] fieldNames, String[] fieldTypes) {
		Form form = getById(formId);
		if(fieldNames != null && fieldNames.length > 0) {
			int i = 0;
			for (String fieldName : fieldNames) {
				if (fieldTypes != null && fieldTypes.length > 0) {
					form.getFields().add(fieldService.createField(fieldName, form.getWorkflow(), FieldType.valueOf(fieldTypes[i])));
				} else {
					form.getFields().add(fieldService.createField(fieldName, form.getWorkflow(), FieldType.text));
				}
				i++;
			}
		}
	}

    public List<String> getMissingPdfFields(Form form) throws IOException {
        if (form.getDocument() != null && form.getDocument().getId() != null && form.getDocument().isPdf()) {
            try (InputStream inputStream = form.getDocument().getInputStream()) {
                if (inputStream == null) {
                    throw new IOException();
                }
                return new ArrayList<>(pdfService.getMissingFormFieldNames(inputStream.readAllBytes(),
                        form.getFields().stream().map(Field::getName).toList()));
            }
        }
        return List.of();
    }

	private List<Field> getFields(InputStream inputStream, Workflow workflow) throws IOException, EsupSignatureRuntimeException {
		List<Field> fields = new ArrayList<>();
		List<Field> fieldsOrdered = new LinkedList<>();
		PDDocument pdDocument = Loader.loadPDF(inputStream.readAllBytes());
		PDFieldTree pdFields = pdfService.getFields(pdDocument);
		if(pdFields != null) {
			Map<String, Integer> pageNrByAnnotDict = pdfService.getPageNumberByAnnotDict(pdDocument);
			for (PDField pdField : pdFields) {
				logger.info(pdField.getFullyQualifiedName() + " finded");
				if(pageNrByAnnotDict.containsKey(pdField.getPartialName())) {
					int page = pageNrByAnnotDict.get(pdField.getPartialName());
					if (pdField instanceof PDTextField) {
						Field field = fieldService.createField(pdField.getPartialName(), workflow, FieldType.text);
						field.setLabel(pdField.getAlternateFieldName());
						field.setRequired(pdField.isRequired());
						field.setReadOnly(pdField.isReadOnly());
						PDFormFieldAdditionalActions pdFormFieldAdditionalActions = pdField.getActions();
						String type = "text";
						if (pdFormFieldAdditionalActions != null) {
							if (pdFormFieldAdditionalActions.getK() != null) {
								type = pdFormFieldAdditionalActions.getK().getType();
							}
							PDAction pdAction = pdFormFieldAdditionalActions.getC();
							if (pdAction != null) {
								String actionsString = pdAction.getCOSObject().getString(COSName.JS);
								if (actionsString != null) {
									computeActions(field, actionsString);
								}
							}
						}
						PDAnnotationWidget pdAnnotationWidget = pdField.getWidgets().get(0);
						PDAnnotationAdditionalActions pdAnnotationAdditionalActions = pdAnnotationWidget.getActions();
						if (pdAnnotationAdditionalActions != null && pdAnnotationAdditionalActions.getCOSObject().size() > 0) {
							if (pdAnnotationAdditionalActions.getCOSObject().getCOSObject(COSName.K) != null) {
								COSObject cosObject = pdAnnotationAdditionalActions.getCOSObject().getCOSObject(COSName.K);
								if(cosObject.getObject() instanceof COSDictionary cosDictionary) {
									type = ((COSString) cosDictionary.getDictionaryObject(COSName.JS)).toString();
								}
							}
						}
						if (type == null || type.equals("text")) {
							field.setType(FieldType.text);
						} else if (type.contains("Time")) {
							field.setType(FieldType.time);
						} else if (type.contains("Date")) {
							field.setType(FieldType.date);
						} else if (type.contains("Number")) {
							field.setType(FieldType.number);
						}
						parseField(field, pdField, pdAnnotationWidget, page);
						fields.add(field);
						logger.info(field.getName() + " added");
					} else if (pdField instanceof PDCheckBox) {
						Field field = fieldService.createField(pdField.getPartialName(), workflow, FieldType.checkbox);
						field.setRequired(pdField.isRequired());
						field.setReadOnly(pdField.isReadOnly());
						field.setLabel(pdField.getAlternateFieldName());
						PDAnnotationWidget pdAnnotationWidget = pdField.getWidgets().get(0);
						parseField(field, pdField, pdAnnotationWidget, page);
						fields.add(field);
						logger.info(field.getName() + " added");
					} else if (pdField instanceof PDRadioButton pdRadioButton) {
						for (PDAnnotationWidget pdAnnotationWidget : pdRadioButton.getWidgets()) {
							if (pdAnnotationWidget.getRectangle() == null) {
								continue;
							}
							Field field = fieldService.createField(pdField.getPartialName(), workflow, FieldType.radio);
							field.setRequired(pdField.isRequired());
							field.setReadOnly(pdField.isReadOnly());
							field.setLabel(pdField.getAlternateFieldName());
							parseField(field, pdField, pdAnnotationWidget, page);
							fields.add(field);
							logger.info(field.getName() + " added");
							break;
						}
					} else if (pdField instanceof PDChoice) {
						Field field = fieldService.createField(pdField.getPartialName(), workflow, FieldType.select);
						field.setRequired(pdField.isRequired());
						field.setReadOnly(pdField.isReadOnly());
						PDAnnotationWidget pdAnnotationWidget = pdField.getWidgets().get(0);
						field.setLabel(pdField.getAlternateFieldName());
						parseField(field, pdField, pdAnnotationWidget, page);
						fields.add(field);
						logger.info(field.getName() + " added");
					}
				}
			}
			fields = fields.stream().sorted(Comparator.comparingInt(Field::getLeftPos)).sorted(Comparator.comparingInt(Field::getTopPos).reversed()).sorted(Comparator.comparingInt(Field::getPage)).collect(Collectors.toList());
			int i = 0;
			for (Field field : fields) {
				i++;
				field.setFillOrder(i);
				fieldService.updateField(field);
				fieldsOrdered.add(field);
			}
		}
		pdDocument.close();
		return fieldsOrdered;
	}

	private void parseField(Field field, PDField pdField, PDAnnotationWidget pdAnnotationWidget, int page) {
		field.setPage(page);
		field.setTopPos((int) (pdAnnotationWidget.getRectangle().getLowerLeftY() + pdField.getWidgets().get(0).getRectangle().getHeight()));
		field.setLeftPos((int) (pdAnnotationWidget.getRectangle().getLowerLeftX()));
		fieldService.updateField(field);
	}

	private void computeActions(Field field, String actionsString) {
		String[] actionsStrings = actionsString.split(";");
		for(String actionString : actionsStrings) {
			String[] nameValues = actionString.trim().split("\\.|,|\\(");
			if (nameValues.length > 1) {
				if(nameValues[0].equals("prefill")) {
					field.setExtValueServiceName(nameValues[1].trim());
					field.setExtValueType(nameValues[2].trim());
					field.setExtValueReturn(nameValues[3].trim().replace(")", ""));
				} else if(nameValues[0].equals("search")) {
					field.setSearchServiceName(nameValues[1].trim());
					field.setSearchType(nameValues[2].trim());
					field.setSearchReturn(nameValues[3].trim().replace(")", ""));
				}
			}
		}
	}

	public List<Form> getFormByNameAndActiveVersion(String name, boolean activeVersion) {
		return formRepository.findFormByNameAndActiveVersionAndDeletedNot(name, activeVersion, true);
	}

	public List<Form> getFormByName(String name) {
		return formRepository.findFormByNameAndDeletedIsNullOrDeletedIsFalse(name);
	}

	@Transactional(readOnly = true)
	public Form getActiveFormByWorkflowId(Long workflowId) {
		return formRepository.findByWorkflowIdEquals(workflowId).stream()
				.filter(form -> !Boolean.TRUE.equals(form.getDeleted()))
				.filter(form -> Boolean.TRUE.equals(form.getActiveVersion()))
				.findFirst()
				.orElseGet(() -> formRepository.findByWorkflowIdEquals(workflowId).stream()
						.filter(form -> !Boolean.TRUE.equals(form.getDeleted()))
						.findFirst()
						.orElse(null));
	}

	@Transactional
	public List<Form> getFormByManagersContains(String eppn) {
		User user = userService.getByEppn(eppn);
		List<Long> workflowIds = workflowRepository.findIdsByManagersIn(user.getEmail(), user.getRoles());
		List<Form> managerForms = new ArrayList<>();
		for(Long workflowId : workflowIds) {
			Form form = getActiveFormByWorkflowId(workflowId);
			if (form != null) {
				managerForms.add(form);
			}
		}
		return managerForms;
	}

	@Transactional
	public String getHelpMessage(String userEppn, Form form) {
		User user = userService.getByEppn(userEppn);
		String messsage = null;
		boolean sendMessage = true;
		if(user.getFormMessages() != null) {
			String[] formMessages = user.getFormMessages().split(" ");
			if(Arrays.asList(formMessages).contains(form.getId().toString())) {
				sendMessage = false;
			}
		}
		if(sendMessage && StringUtils.hasText(form.getMessage())) {
			messsage = form.getMessage();
		}
		return messsage;
	}

	@Transactional
	public boolean getModel(Long id, HttpServletResponse httpServletResponse) throws IOException {
		Form form = getById(id);
		Document attachment = documentService.getById(form.getDocument().getId());
		if (attachment != null) {
			webUtilsService.copyFileStreamToHttpResponse(attachment.getFileName(), attachment.getContentType(), "attachment", attachment.getInputStream(), httpServletResponse);
			return true;
		}
		return false;
	}

	public List<Form> getManagerForms(List<Tag> selectedTags, Boolean activeVersion, String userEppn) {
		User manager = userService.getByEppn(userEppn);
		Set<Form> formsManaged = new HashSet<>();
		for (String role : manager.getManagersRoles()) {
			formsManaged.addAll(formRepository.findByManagerRole(role));
		}
        List<Form> resultForms = new ArrayList<>(formsManaged);
        if(activeVersion != null) {
            resultForms = formsManaged.stream().filter(f -> f.getActiveVersion().equals(activeVersion)).toList();
        }
        if(selectedTags != null && !selectedTags.isEmpty()) {
            List<Long> selectedTagIds = selectedTags.stream().map(Tag::getId).toList();
            resultForms = formsManaged.stream().filter(f -> TagService.matchesTags(f.getTags(), selectedTagIds)).toList();
        }
		return resultForms;
	}

	@Transactional
	public void updateSignRequestParams(Long formId, InputStream inputStream) {
		Form form = getById(formId);
		String signRequestParamsDetectionPattern = null;
		if(form.getWorkflow() != null && StringUtils.hasText(form.getWorkflow().getSignRequestParamsDetectionPattern())) {
			signRequestParamsDetectionPattern = form.getWorkflow().getSignRequestParamsDetectionPattern();
		}
		List<SignRequestParams> findedSignRequestParams = signRequestParamsService.scanSignatureFields(inputStream, null,0, signRequestParamsDetectionPattern, true, false);
		if(!findedSignRequestParams.isEmpty()) {
			int i = 0;
			for (WorkflowStep workflowStep : form.getWorkflow().getWorkflowSteps()) {
				workflowStep.getSignRequestParams().clear();
				if(findedSignRequestParams.size() > i) {
					workflowStep.getSignRequestParams().add(findedSignRequestParams.get(i));
				} else {
					break;
				}
				i++;
			}
		}
	}

	@Transactional
	public void setSignRequestParamsSteps(Long formId, Map<Long, Integer> signRequestParamsSteps) {
		Form form = getById(formId);
		List<WorkflowStep> workflowSteps = form.getWorkflow().getWorkflowSteps();
		Map<Long, SignRequestParams> formParams = new HashMap<>();
		for (WorkflowStep workflowStep : workflowSteps) {
			for (SignRequestParams signRequestParams : workflowStep.getSignRequestParams()) {
				formParams.put(signRequestParams.getId(), signRequestParams);
			}
		}
		if (!formParams.keySet().containsAll(signRequestParamsSteps.keySet())) {
			throw new AccessDeniedException("signRequestParamsId");
		}
		for (WorkflowStep workflowStep : workflowSteps) {
			workflowStep.getSignRequestParams().clear();
		}
		for (Map.Entry<Long, Integer> entry : signRequestParamsSteps.entrySet()) {
			workflowSteps.get(entry.getValue() - 1).getSignRequestParams().add(formParams.get(entry.getKey()));
		}
	}

	@Transactional
	public Long addSignRequestParamsSteps(Long formId, Integer step, Integer signPageNumber, Integer xPos, Integer yPos, Integer commentWidth, Integer commentHeight) {
		Form form = getById(formId);
		validateSpotBounds(form, signPageNumber, xPos, yPos, commentWidth, commentHeight);
		WorkflowStep workflowStep = form.getWorkflow().getWorkflowSteps().get(step - 1);
		if (!workflowStep.getMultiSign() && !workflowStep.getSignRequestParams().isEmpty()) {
			throw new EsupSignatureRuntimeException(messageSource.getMessage("signSpot.error.multiSign", null, LocaleContextHolder.getLocale()));
		}
		SignRequestParams signRequestParams = signRequestParamsService.createSignRequestParams(signPageNumber, xPos, yPos);
		signRequestParams.setSignWidth(commentWidth);
		signRequestParams.setSignHeight(commentHeight);
		workflowStep.getSignRequestParams().add(signRequestParams);
		return signRequestParams.getId();
	}

	private void validateSpotBounds(Form form, Integer pageNumber, Integer posX, Integer posY, Integer signWidth, Integer signHeight) {
		if(form.getDocument() == null || !form.getDocument().isPdf()) {
			return;
		}
		int resolvedPageNumber = pageNumber == null || pageNumber < 1 ? 1 : pageNumber;
		int resolvedX;
		if (posX == null) {
			resolvedX = 0;
		} else {
			resolvedX = posX;
		}
		int resolvedY;
		if (posY == null) {
			resolvedY = 0;
		} else {
			resolvedY = posY;
		}
		int resolvedWidth;
		if (signWidth == null) {
			resolvedWidth = 200;
		} else {
			resolvedWidth = signWidth;
		}
		int resolvedHeight;
		if (signHeight == null) {
			resolvedHeight = 100;
		} else {
			resolvedHeight = signHeight;
		}
		PdfParameters pdfParameters = pdfService.getPdfParameters(form.getDocument().getInputStream(), resolvedPageNumber);
		if(pdfParameters == null) {
			return;
		}
		boolean outOfBounds = resolvedWidth <= 0
				|| resolvedHeight <= 0
				|| resolvedX < 0
				|| resolvedY < 0
				|| resolvedX + resolvedWidth > pdfParameters.getWidth()
				|| resolvedY + resolvedHeight > pdfParameters.getHeight();
		if(outOfBounds) {
			throw new EsupSignatureRuntimeException("L'emplacement de signature doit etre entierement dans une page");
		}
	}

	@Transactional
	public void removeSignRequestParamsSteps(Long formId, Long signRequestParamsId) {
		Form form = getById(formId);
		SignRequestParams signRequestParams = form.getWorkflow().getWorkflowSteps().stream()
				.flatMap(workflowStep -> workflowStep.getSignRequestParams().stream())
				.filter(params -> params.getId().equals(signRequestParamsId))
				.findFirst()
				.orElseThrow(() -> new AccessDeniedException("signRequestParamsId"));
		long nbLiveWorkflowStepContainingParams = 0;
		for(WorkflowStep workflowStep : form.getWorkflow().getWorkflowSteps()) {
			workflowStep.getSignRequestParams().remove(signRequestParams);
			List<LiveWorkflowStep> liveWorkflowSteps = liveWorkflowStepRepository.findByWorkflowStep(workflowStep);
			nbLiveWorkflowStepContainingParams += liveWorkflowSteps.stream().filter(liveWorkflowStep -> liveWorkflowStep.getSignRequestParams().contains(signRequestParams)).count();
		}
		if(nbLiveWorkflowStepContainingParams == 0) {
			signRequestParamsService.delete(signRequestParamsId);
		}
	}

	@Transactional
    public InputStream getJsonFormSetup(Long id) throws IOException {
		Form form = getById(id);
		ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        if (form.getWorkflow() != null) {
            workflowRepository.findStepsWithUsersForExport(Set.of(form.getWorkflow().getId()));
            workflowRepository.findUsersForExport(Set.of(form.getWorkflow().getId()));
        }
		objectMapper.writer().writeValue(outputStream, form);
		return new ByteArrayInputStream(outputStream.toByteArray());
    }

    @Transactional
	public void setFormSetupFromJson(Long id, InputStream inputStream, String authUserEppn) throws IOException {
		Form form = getById(id);
		Form formSetup = objectMapper.readValue(inputStream.readAllBytes(), Form.class);
		for(Field field : form.getFields()) {
			Optional<Field> optFieldSetup = formSetup.getFields().stream().filter(field1 -> field1.getName().equals(field.getName())).findFirst();
			if(optFieldSetup.isPresent()) {
				Field fieldSetup = optFieldSetup.get();
				List<Long> workflowStepsIds = new ArrayList<>();
				for(WorkflowStep workflowStep : fieldSetup.getWorkflowSteps()) {
					workflowStepsIds.add(form.getWorkflow().getWorkflowSteps().get(formSetup.getWorkflow().getWorkflowSteps().stream().map(WorkflowStep::getId).toList().indexOf(workflowStep.getId())).getId());
				}
				fieldService.updateField(field.getId(), fieldSetup.getDescription(), fieldSetup.getType(), fieldSetup.getFavorisable(), fieldSetup.getRequired(), fieldSetup.getReadOnly(), fieldSetup.getExtValueServiceName(), fieldSetup.getExtValueType(), fieldSetup.getExtValueReturn(), fieldSetup.getSearchServiceName(), fieldSetup.getSearchType(), fieldSetup.getSearchReturn(), fieldSetup.getStepZero(), workflowStepsIds);
			}
		}
		formSetup.setName(form.getName());
		formSetup.setTitle(form.getTitle());
		formSetup.setWorkflow(null);
		updateForm(id, formSetup, formSetup.getAuthorizedShareTypes().stream().map(Enum::name).toList().toArray(String[]::new), false, authUserEppn);
	}

	public void nullifyForm(Form form) {
		List<Data> datas = dataRepository.findByFormId(form.getId());
		for(Data data : datas) {
			data.setForm(null);
		}
	}

	@Transactional
	public int getTotalPagesCount(Long id) {
		Form form = getById(id);
		return pdfService.getPdfParameters(form.getDocument().getInputStream(), 1).getTotalNumberOfPages();
	}

	@Transactional
	public String getByIdJson(Long id) throws JsonProcessingException {
        FormProjectionDto view = formRepository.getByIdJson(id);
        if (view != null && view.getWorkflow() != null) {
            workflowRepository.findStepsWithUsersForExport(Set.of(view.getWorkflow().getId()));
            workflowRepository.findUsersForExport(Set.of(view.getWorkflow().getId()));
        }
		return objectMapper.writeValueAsString(view);
	}

	public List<SignRequestParams> getSpots(Long id) {
		Form form = getById(id);
		return form.getSignRequestParams();
	}


	public Map<Integer, Long> getSrpMap(Form form) {
		Map<Integer, Long> srpMap = new HashMap<>();
		for (WorkflowStep workflowStep : form.getWorkflow().getWorkflowSteps()) {
			for (SignRequestParams signRequestParams : workflowStep.getSignRequestParams()) {
				srpMap.put(form.getWorkflow().getWorkflowSteps().indexOf(workflowStep) + 1, signRequestParams.getId());
			}
		}
		if(srpMap.isEmpty()) {
			int i = 1;
			for(SignRequestParams signRequestParams : form.getWorkflow()
                    .getWorkflowSteps()
                    .stream()
                    .flatMap(ws -> ws.getSignRequestParams().stream())
                    .toList()) {
				srpMap.put(i, signRequestParams.getId());
				i++;
			}
		}
		return srpMap;
	}

	@Transactional
    public String getAllFormsJson() throws JsonProcessingException {
        List<FormProjectionDto> views = formRepository.findAllJson();
        Set<Long> ids = views.stream().map(FormProjectionDto::getWorkflow)
                .filter(Objects::nonNull).map(Workflow::getId).collect(Collectors.toSet());
        if (!ids.isEmpty()) {
            workflowRepository.findStepsWithUsersForExport(ids);
            workflowRepository.findUsersForExport(ids);
        }
		return objectMapper.writeValueAsString(views);
	}

}
